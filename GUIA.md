# Guía paso a paso para el examen: refactoring de pedidos

## Objetivo de la presentación

Al finalizar, `OrderService` debe coordinar el caso de uso sin crear ni conocer implementaciones concretas. La solución debe demostrar:

- **OCP:** agregar clientes o medios de pago sin modificar las clases existentes.
- **DIP:** depender de interfaces y recibir las dependencias por constructor.
- **SRP:** separar validación, descuentos, pagos, notificaciones y persistencia.
- **ISP:** usar contratos pequeños y específicos.
- **Strategy:** encapsular algoritmos de descuento y pago.

### 1. Verificar la línea base

Desde la raíz del proyecto ejecutar:

```bash
mvn test
```

Antes de modificar el código, el proyecto debe:

- Terminar con código de salida `0`.
- Ejecutar el escenario Cucumber existente.
- Mostrar un importe final de `1000` para el subtotal regular de `1000`.

Esta ejecución sirve como línea base. Los cambios posteriores deben conservar este comportamiento hasta incorporar nuevas funcionalidades.

### 2. Dejar implementaciones concretas preparadas y probadas

No conviene integrar todas las implementaciones de una vez. Pueden estar creadas previamente, siempre que sean funcionales y puedan explicarse:

| Archivo preparado | Responsabilidad | Contrato esperado |
|---|---|---|
| `RegularDiscount` | Devuelve el subtotal sin descuento | `DiscountStrategy` |
| `PremiumDiscount` | Devuelve el 90 % del subtotal | `DiscountStrategy` |
| `VipDiscount` | Devuelve el 80 % del subtotal | `DiscountStrategy` |
| `CreditCardPaymentProcessor` | Aprueba pagos con tarjeta mayores que cero | `PaymentProcessor` |
| `EmailNotificationService` | Envía la notificación por correo | `Notifier` |
| `OrderRepository` | Persiste el pedido | `OrderStore` |

Una implementación preparada debe tener una responsabilidad clara y código ejecutable. No debe quedar como una clase vacía o sin pruebas.

---

## 1. Parametrizar Cucumber

### Qué se modifica

- `procesar_pedido.feature`
- `OrderStepDefinitions.java`

### Cambio en el escenario

Se reemplazan los valores fijos por datos del escenario:

```gherkin
Scenario: Procesar un pedido correctamente
  Given un pedido con un subtotal de 1000
  And el cliente es REGULAR
  And el método de pago es CREDIT_CARD
  When proceso el pedido
  Then el pedido debe ser aprobado
  And el importe final debe ser 1000
```

### Cambio en los pasos

Agregar variables para el tipo de cliente y el método de pago:

```java
private String customerType;
private String paymentType;

@And("el cliente es {word}")
public void elClienteEs(String customerType) {
    this.customerType = customerType;
}

@And("el método de pago es {word}")
public void elMetodoDePagoEs(String paymentType) {
    this.paymentType = paymentType;
}
```

En el paso de ejecución se deben utilizar los valores recibidos:

```java
approved = orderService.process(order, customerType, paymentType);
```

### Verificación

```bash
mvn test
```

El escenario `REGULAR` con `CREDIT_CARD` debe seguir aprobándose con importe `1000`.

**Principios demostrados:** OCP y DIP, porque las pruebas dejan de fijar internamente valores concretos y pasan a expresar casos mediante datos.

---

## 2. Extraer las estrategias de descuento

### Problema

`OrderService` contiene condicionales como:

```java
if (customerType.equals("PREMIUM")) {
    // 10 % de descuento
} else if (customerType.equals("VIP")) {
    // 20 % de descuento
}
```

Agregar otro tipo obliga a modificar esta clase.

### 2.1. Crear el contrato

Durante la presentación se puede escribir:

```java
public interface DiscountStrategy {
    double applyDiscount(double amount);
}
```

### 2.2. Implementar las estrategias preparadas

Las clases concretas deben implementar el mismo contrato:

```java
public class RegularDiscount implements DiscountStrategy {
    @Override
    public double applyDiscount(double amount) {
        return amount;
    }
}

public class PremiumDiscount implements DiscountStrategy {
    @Override
    public double applyDiscount(double amount) {
        return amount * 0.90;
    }
}

public class VipDiscount implements DiscountStrategy {
    @Override
    public double applyDiscount(double amount) {
        return amount * 0.80;
    }
}
```

Cada clase necesita además un criterio para identificar qué cliente admite. Por ejemplo:

```java
public boolean supports(String customerType);
```

Si se mantiene el contrato mínimo solicitado, puede añadirse este método a una interfaz separada o crear una variante acordada con el proyecto:

```java
public interface DiscountPolicy extends DiscountStrategy {
    boolean supports(String customerType);
}
```

### 2.3. Integrar las estrategias en `OrderService`

El servicio recibe una lista de estrategias por constructor:

```java
public OrderService(List<DiscountStrategy> discountStrategies,
                    ... /* resto de dependencias */) {
    this.discountStrategies = discountStrategies;
}
```

Para cada tipo se selecciona la estrategia compatible y se aplica el importe:

```java
public double calculateTotal(Order order, String customerType) {
    validate(order);

    return discountStrategies.stream()
        .filter(strategy -> strategy.supports(customerType))
        .findFirst()
        .orElseThrow(() ->
            new IllegalArgumentException("Tipo de cliente inválido: " + customerType))
        .applyDiscount(order.getSubtotal());
}
```

El método anterior requiere que las estrategias de descuento tengan `supports(...)`. Si se conserva exactamente `DiscountStrategy` con un solo método, la selección puede realizarse mediante una estrategia concreta recibida según el tipo desde Cucumber.

### 2.4. Agregar escenarios

Añadir a `procesar_pedido.feature`:

```gherkin
Scenario: Cliente premium
  Given un pedido con un subtotal de 1000
  And el cliente es PREMIUM
  And el método de pago es CREDIT_CARD
  When proceso el pedido
  Then el pedido debe ser aprobado
  And el importe final debe ser 900

Scenario: Cliente vip
  Given un pedido con un subtotal de 1000
  And el cliente es VIP
  And el método de pago es CREDIT_CARD
  When proceso el pedido
  Then el pedido debe ser aprobado
  And el importe final debe ser 800
```

### Verificación

```bash
mvn test
```

Debe verificarse:

- `REGULAR`: `1000`
- `PREMIUM`: `900`
- `VIP`: `800`
- Un tipo desconocido lanza una excepción controlada.

**Explicación oral:** `VipDiscount` implementa `DiscountStrategy`, por lo que `OrderService` no conoce el algoritmo concreto ni necesita una rama `if` para aplicar el 20 %.

---

## 3. Desacoplar el medio de pago

### Problema

`OrderService` crea directamente `CreditCardPayment` y decide internamente si puede procesar el método de pago.

### 3.1. Crear el contrato

```java
public interface PaymentProcessor {
    boolean supports(String paymentType);
    boolean pay(double total);
}
```

### 3.2. Implementar el procesador preparado

`CreditCardPaymentProcessor` puede sustituir o adaptar `CreditCardPayment`:

```java
public class CreditCardPaymentProcessor implements PaymentProcessor {
    @Override
    public boolean supports(String paymentType) {
        return "CREDIT_CARD".equals(paymentType);
    }

    @Override
    public boolean pay(double total) {
        return total > 0;
    }
}
```

### 3.3. Inyectar los procesadores

Modificar el constructor para recibir las abstracciones:

```java
public OrderService(List<PaymentProcessor> paymentProcessors,
                    ... /* resto de dependencias */) {
    this.paymentProcessors = paymentProcessors;
}
```

Dentro de `process(...)`:

```java
PaymentProcessor processor = paymentProcessors.stream()
    .filter(payment -> payment.supports(paymentType))
    .findFirst()
    .orElseThrow(() ->
        new IllegalArgumentException("Método de pago inválido: " + paymentType));

if (!processor.pay(total)) {
    return false;
}
```

### Verificación

```bash
mvn test
```

El escenario `CREDIT_CARD` debe seguir aprobándose. Para un método desconocido debe aparecer una excepción con el tipo solicitado.

**Explicación oral:** agregar PayPal solo requiere una nueva implementación de `PaymentProcessor`; no es necesario modificar el flujo principal de `OrderService`.

---

## 4. Separar la validación

### Problema

La validación todavía forma parte de `OrderService` y mezcla otra responsabilidad con la coordinación del caso de uso.

### Crear el contrato

```java
public class OrderValidator {
    public void validate(Order order) {
        if (order == null || order.getSubtotal() <= 0) {
            throw new IllegalArgumentException("Pedido inválido");
        }
    }
}
```

### Integración

La dependencia se recibe por constructor:

```java
private final OrderValidator validator;

public OrderService(OrderValidator validator,
                    ... /* resto de dependencias */) {
    this.validator = validator;
}

public boolean process(Order order, String customerType,
                       String paymentType) {
    validator.validate(order);
    // resto del flujo
}
```

Para cumplir estrictamente DIP, el contrato puede ser una interfaz `OrderValidator` y una implementación concreta separada.

### Verificación
#### 4.1 Agregar el .feature de fallos de pedidos

```
Feature: Fallos de pedidos 
    Scenario: Rechazar un método de pago desconocido
    Given un pedido con un subtotal de 1000
    And el cliente es REGULAR
    And el método de pago es UNKNOWN
    When proceso el pedido
    Then debe producirse una excepción por método de pago inválido

  Scenario: Rechazar un pedido con subtotal inválido
    Given un pedido con un subtotal de 0
    And el cliente es REGULAR
    And el método de pago es CREDIT_CARD
    When proceso el pedido
    Then debe producirse una excepción por pedido inválido
```

**Explicación oral:** validar un pedido es una responsabilidad independiente. `OrderService` pregunta al validador si el pedido es válido y no conoce sus reglas internas.

---

## 5. Separar las notificaciones

### Crear un contrato pequeño

```java
public interface Notifier {
    void send(String message);
}
```

### Implementar el servicio preparado

```java
public class EmailNotificationService implements Notifier {
    @Override
    public void send(String message) {
        System.out.println(message);
    }
}
```

### Integrar la dependencia

```java
private final Notifier notifier;

public OrderService(..., Notifier notifier, ... /* resto de dependencias */) {
    this.notifier = notifier;
}

notifier.send("Pedido procesado");
```

**Explicación oral:** el canal de notificación depende de un contrato. Puede reemplazarse por SMS o una cola sin modificar el método `process(...)`.

---

## 6. Desacoplar la persistencia

### Crear el contrato

```java
public interface OrderStore {
    void save(Order order);
}
```

### Adaptar el repositorio

```java
public class OrderRepository implements OrderStore {
    @Override
    public void save(Order order) {
        if (order == null) {
            throw new IllegalArgumentException("Pedido inválido");
        }

        System.out.println("Pedido guardado: " + order.getSubtotal());
    }
}
```

### Integrar por constructor

```java
private final OrderStore orderStore;

public OrderService(..., OrderStore orderStore) {
    this.orderStore = orderStore;
}

orderStore.save(order);
```

**Explicación oral:** `OrderService` no conoce si el pedido se guarda en memoria, en una base de datos o en otro mecanismo. Solo usa el contrato `OrderStore`.

---

## 7. Convertir `OrderService` en coordinador

Después de aplicar las etapas, `process(...)` debe conservar un único flujo claro:

1. Validar el pedido.
2. Calcular el total aplicando la estrategia de descuento.
3. Seleccionar el procesador de pago.
4. Ejecutar el pago.
5. Enviar la notificación.
6. Persistir el pedido.

Ejemplo conceptual:

```java
public boolean process(Order order, String customerType,
                       String paymentType) {
    validator.validate(order);

    double total = calculateTotal(order, customerType);

    PaymentProcessor processor = findPaymentProcessor(paymentType);

    if (!processor.pay(total)) {
        return false;
    }

    notifier.send("Pedido procesado");
    orderStore.save(order);
    return true;
}
```

`calculateTotal(...)` debe recibir el tipo de cliente:

```java
public double calculateTotal(Order order, String customerType) {
    validator.validate(order);

    DiscountStrategy strategy = findDiscountStrategy(customerType);
    return strategy.applyDiscount(order.getSubtotal());
}
```

`OrderService` ya no debe:

- Crear `CreditCardPayment` con `new`.
- Crear `EmailNotification` con `new`.
- Crear `OrderRepository` con `new`.
- Contener condicionales sobre clientes.
- Contener condicionales sobre medios de pago.

---

## 8. Configurar las dependencias en Cucumber

Dado que el proyecto no tiene un contenedor de inyección de dependencias, la composición puede hacerse en `OrderStepDefinitions`:

```java
private final List<DiscountStrategy> discountStrategies = List.of(
    new RegularDiscount(),
    new PremiumDiscount(),
    new VipDiscount()
);

private final List<PaymentProcessor> paymentProcessors = List.of(
    new CreditCardPaymentProcessor()
);

private final OrderService orderService = new OrderService(
    discountStrategies,
    paymentProcessors,
    new OrderValidator(),
    new EmailNotificationService(),
    new OrderRepository()
);
```

Esta composición pertenece al paso de pruebas porque Cucumber actúa como raíz de composición del flujo actual. En una aplicación mayor sería responsabilidad de un contenedor o una clase de composición independiente.

---

## 9. Verificar el resultado final

Ejecutar desde la raíz:

```bash
mvn test
```

La corrección debe considerarse terminada si:

- Maven finaliza con código de salida `0`.
- Todos los escenarios Cucumber pasan.
- `REGULAR` devuelve `1000`.
- `PREMIUM` devuelve `900`.
- `VIP` devuelve `800`.
- Los pagos con importe mayor que cero se aprueban.
- Un cliente desconocido lanza una excepción controlada.
- Un método de pago desconocido lanza una excepción controlada.
- Un subtotal menor o igual que cero lanza `Pedido inválido`.
- `OrderService` no crea implementaciones concretas con `new`.
- `OrderService` no contiene condicionales por tipo de cliente o pago.
- Las validaciones y dependencias están separadas del flujo principal.

## 10. Resumen para la defensa oral

Para cada implementación concreta deben poder explicarse tres elementos:

1. **Responsabilidad:** qué hace esa clase.
2. **Contrato:** qué interfaz implementa y qué método debe cumplir.
3. **Separación:** por qué esa responsabilidad no pertenece a `OrderService`.

### Ejemplo: `VipDiscount`

- **Responsabilidad:** aplicar un 20 % de descuento a clientes VIP.
- **Contrato:** implementa `DiscountStrategy` mediante `applyDiscount(double amount)`.
- **Separación:** encapsula el algoritmo para que `OrderService` solo seleccione y utilice una estrategia.

### Ejemplo: `CreditCardPaymentProcessor`

- **Responsabilidad:** procesar pagos con tarjeta de crédito.
- **Contrato:** implementa `PaymentProcessor` mediante `supports(...)` y `pay(...)`.
- **Separación:** permite agregar otros medios de pago sin modificar el flujo de procesamiento.

### Ejemplo: `EmailNotificationService`

- **Responsabilidad:** enviar notificaciones por correo.
- **Contrato:** implementa `Notifier.send(...)`.
- **Separación:** `OrderService` coordina cuándo notificar, pero no sabe cómo se envía el mensaje.

### Ejemplo: `OrderRepository`

- **Responsabilidad:** persistir pedidos.
- **Contrato:** implementa `OrderStore.save(...)`.
- **Separación:** el servicio depende de una abstracción y puede cambiar el mecanismo de almacenamiento sin alterar el caso de uso.

## Resultado final

La presentación debe cerrar mostrando:

- Estrategias de descuento configurables.
- Estrategias de pago configurables.
- Validación separada.
- Notificación delegada.
- Persistencia desacoplada.
- Dependencias configuradas fuera de `OrderService`.
- Pruebas Cucumber parametrizadas y aprobadas.