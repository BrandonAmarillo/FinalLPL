# Paso a paso — Corrección del procesamiento de pedidos

## 1. Problema a resolver

El sistema calcula y procesa pedidos, pero `OrderService` concentra varias responsabilidades: validar, aplicar descuentos, cobrar, enviar una notificación y guardar el pedido. Además, utiliza condicionales por cadena de texto y crea directamente las dependencias concretas.

Consecuencias:

- Agregar un tipo de cliente o de pago obliga a modificar `OrderService`.
- Las pruebas requieren modificar valores fijos dentro del código.
- Cambiar el método de pago, la notificación o la persistencia puede afectar a la clase principal.
- `calculateTotal(Order)` devuelve el subtotal sin aplicar descuentos.
- El comportamiento está relacionado con datos recibidos desde Cucumber mediante `customerType` y `paymentType`.

El objetivo es lograr que el pedido:

1. Reciba el tipo de cliente y el método de pago.
2. Calcule el importe con el descuento correspondiente.
3. Realice el pago mediante una estrategia seleccionada.
4. Notifique y persista el pedido sin acoplarse a implementaciones concretas.

---

## 2. Violaciones de los principios SOLID

### Principio de Responsabilidad Única — SRP

`OrderService.process(...)` valida, calcula descuentos, procesa pagos, envía correos y guarda pedidos. Una sola clase tiene muchas razones para cambiar.

### Principio de Abierto/Cerrado — OCP

Los descuentos y tipos de pago se resuelven mediante condicionales:

```java
if (customerType.equals("PREMIUM")) {
    // descuento del 10 %
} else if (customerType.equals("VIP")) {
    // descuento del 20 %
}
```

Agregar `GOLD` o `PAYPAL` requiere modificar una clase existente.

### Principio de Sustitución de Liskov — LSP

La solución puede vulnerar indirectamente LSP si las implementaciones futuras tienen comportamientos incompatibles con sus interfaces. Las implementaciones nuevas deben cumplir el mismo contrato y sustituirse sin cambiar `OrderService`.

### Principio de Segregación de Interfaces — ISP

Si se utiliza una interfaz demasiado grande, las clases que no usan todos sus métodos se verán obligadas a implementarlos. Se deben crear contratos pequeños y específicos, por ejemplo `DiscountPolicy`, `PaymentProcessor`, `Notifier` y `OrderStore`.

### Principio de Inversión de Dependencias — DIP

`OrderService` crea instancias concretas como `CreditCardPayment`, `EmailNotification` y `OrderRepository`. Por ello depende de detalles inferiores en lugar de abstracciones.

---

## 3. Patrón de diseño recomendado

### Patrón Strategy

Se utilizará **Strategy** para encapsular comportamientos que pueden cambiar:

- Estrategias de descuento por tipo de cliente.
- Estrategias de pago por método de pago.

Cada estrategia proporciona una implementación independiente de una interfaz. El servicio selecciona una estrategia y la ejecuta sin condicionales de tipos escritos en la misma clase.

### Patrón Dependency Injection

Las estrategias y los servicios secundarios se recibirán por constructor. Esto facilita cambiar una implementación y permite reemplazar dependencias por objetos simulados en pruebas.

---

# Pasos de corrección

## Paso 1: Parametrizar el escenario de Cucumber

Actualice el archivo `procesar_pedido.feature` para que los datos no estén codificados dentro del `StepDefinitions`:

```gherkin
Feature: Procesamiento de pedidos

  Scenario: Procesar un pedido correctamente
    Given un pedido con un subtotal de 1000
    And el cliente es REGULAR
    And el método de pago es CREDIT_CARD
    When proceso el pedido
    Then el pedido debe ser aprobado
    And el importe final debe ser 1000
```

Guarde los valores en el paso correspondiente:

```java
@And("el cliente es {word}")
public void elClienteEs(String customerType) {
    this.customerType = customerType;
}

@And("el método de pago es {word}")
public void elMetodoDePagoEs(String paymentType) {
    this.paymentType = paymentType;
}

@When("proceso el pedido")
public void procesoElPedido() {
    finalAmount = orderService.calculateTotal(order);
    approved = orderService.process(order, customerType, paymentType);
}
```

Elimine de `procesoElPedido()` los valores fijos `"REGULAR"` y `"CREDIT_CARD"`.

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

El escenario debe continuar encontrando los pasos y aprobar el pedido. Si falla, confirme primero las expresiones Gherkin y los nombres de los métodos anotados.

---

## Paso 2: Crear interfaces pequeñas

Cree contratos separados según cada responsabilidad.

### `DiscountPolicy.java`

```java
package com.example.orders;

public interface DiscountPolicy {
    boolean supports(String customerType);

    double apply(double subtotal);
}
```

### `PaymentProcessor.java`

```java
package com.example.orders;

public interface PaymentProcessor {
    boolean supports(String paymentType);

    boolean pay(double total);
}
```

### `Notifier.java`

```java
package com.example.orders;

public interface Notifier {
    void send(String message);
}
```

### `OrderStore.java`

```java
package com.example.orders;

public interface OrderStore {
    void save(Order order);
}
```

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

En este momento el proyecto puede seguir funcionando mientras las clases existentes sean adaptadas en los pasos siguientes.

---

## Paso 3: Implementar las estrategias de descuento

La estrategia por defecto no aplica descuento. Las estrategias PREMIUM y VIP encapsulan sus propios porcentajes.

```java
public class RegularDiscount implements DiscountPolicy {
    @Override
    public boolean supports(String customerType) {
        return "REGULAR".equals(customerType);
    }

    @Override
    public double apply(double subtotal) {
        return subtotal;
    }
}

public class PremiumDiscount implements DiscountPolicy {
    @Override
    public boolean supports(String customerType) {
        return "PREMIUM".equals(customerType);
    }

    @Override
    public double apply(double subtotal) {
        return subtotal * 0.90;
    }
}

public class VipDiscount implements DiscountPolicy {
    @Override
    public boolean supports(String customerType) {
        return "VIP".equals(customerType);
    }

    @Override
    public double apply(double subtotal) {
        return subtotal * 0.80;
    }
}
```

No debe quedar ningún `if` con tipos de cliente dentro de `OrderService`.

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

Agregue escenarios de prueba para REGULAR, PREMIUM y VIP si desea comprobar los porcentajes:

```gherkin
# Ejemplo PREMIUM
Given un pedido con un subtotal de 1000
And el cliente es PREMIUM
And el método de pago es CREDIT_CARD
When proceso el pedido
Then el pedido debe ser aprobado
And el importe final debe ser 900
```

---

## Paso 4: Implementar la estrategia de pago

Adapte `CreditCardPayment` para que siga el contrato `PaymentProcessor`:

```java
public class CreditCardPayment implements PaymentProcessor {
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

La selección se puede realizar mediante búsqueda en una colección, sin condicionales dentro de `OrderService`:

```java
PaymentProcessor payment = paymentProcessors.stream()
    .filter(processor -> processor.supports(paymentType))
    .findFirst()
    .orElseThrow(() -> new IllegalArgumentException(
        "Método de pago no soportado: " + paymentType));
```

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

Debe aprobarse al menos el escenario con `CREDIT_CARD`. Si se agrega otro método de pago, se crea otra clase Strategy sin modificar `OrderService`.

---

## Paso 5: Adicionar las dependencias mediante constructor

Adapte `EmailNotification` e `OrderRepository` para implementar sus interfaces:

```java
public class EmailNotification implements Notifier {
    @Override
    public void send(String message) {
        System.out.println(message);
    }
}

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

Inyecte todas las dependencias en `OrderService`:

```java
public class OrderService {
    private final List<DiscountPolicy> discountPolicies;
    private final List<PaymentProcessor> paymentProcessors;
    private final Notifier notifier;
    private final OrderStore orderStore;

    public OrderService(List<DiscountPolicy> discountPolicies,
                        List<PaymentProcessor> paymentProcessors,
                        Notifier notifier,
                        OrderStore orderStore) {
        this.discountPolicies = discountPolicies;
        this.paymentProcessors = paymentProcessors;
        this.notifier = notifier;
        this.orderStore = orderStore;
    }

    // Los métodos process y calculateTotal se implementan en el paso siguiente.
}
```

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

El paso puede requerir actualizar momentáneamente la construcción de `OrderService` en `OrderStepDefinitions` hasta completar el constructor.

---

## Paso 6: Reducir `OrderService` a la coordinación del caso de uso

Primero seleccione la estrategia de descuento y calcule el total:

```java
public double calculateTotal(Order order) {
    validate(order);

    String customerType = currentCustomerType;

    DiscountPolicy discount = discountPolicies.stream()
        .filter(policy -> policy.supports(customerType))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException(
            "Tipo de cliente no soportado: " + customerType));

    return discount.apply(order.getSubtotal());
}
```

Como `calculateTotal(Order)` no recibe el tipo de cliente en el código original, hay dos opciones válidas:

- Cambiar su firma a `calculateTotal(Order, String customerType)`.
- Mantener el tipo de cliente como parte del pedido.

La opción más clara para esta práctica es cambiar la firma:

```java
public double calculateTotal(Order order, String customerType) {
    validate(order);

    DiscountPolicy discount = discountPolicies.stream()
        .filter(policy -> policy.supports(customerType))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException(
            "Tipo de cliente no soportado: " + customerType));

    return discount.apply(order.getSubtotal());
}
```

Entonces el flujo completo queda así:

```java
public boolean process(Order order, String customerType,
                       String paymentType) {
    validate(order);

    double total = calculateTotal(order, customerType);

    PaymentProcessor payment = paymentProcessors.stream()
        .filter(processor -> processor.supports(paymentType))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException(
            "Método de pago no soportado: " + paymentType));

    if (!payment.pay(total)) {
        return false;
    }

    notifier.send("Pedido procesado");
    orderStore.save(order);
    return true;
}

private void validate(Order order) {
    if (order == null || order.getSubtotal() <= 0) {
        throw new IllegalArgumentException("Pedido inválido");
    }
}
```

Actualice Cucumber:

```java
@When("proceso el pedido")
public void procesoElPedido() {
    finalAmount = orderService.calculateTotal(order, customerType);
    approved = orderService.process(order, customerType, paymentType);
}
```

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

La salida debe indicar que los escenarios pasan y que no existen errores de compilación.

---

## Paso 7: Configurar las dependencias en Cucumber

Como ya no se debe usar `new` dentro de `OrderService`, cree las listas en el `StepDefinitions`:

```java
@Given("un pedido con un subtotal de {int}")
public void unPedidoConSubtotal(int subtotal) {
    List<DiscountPolicy> discounts = List.of(
        new RegularDiscount(),
        new PremiumDiscount(),
        new VipDiscount()
    );

    List<PaymentProcessor> payments = List.of(
        new CreditCardPayment()
    );

    orderService = new OrderService(
        discounts,
        payments,
        new EmailNotification(),
        new OrderRepository()
    );

    order = new Order(subtotal);
}
```

En una aplicación real, esta composición se delegaría a un contenedor de dependencias. En esta práctica, Cucumber puede realizarla explícitamente.

**Prueba obligatoria al terminar el paso:**

```bash
mvn test
```

Este paso completa la sustitución de implementaciones concretas dentro de `OrderService` por interfaces inyectadas.

---

## Paso 8: Verificación funcional completa

Ejecute nuevamente todas las pruebas desde la raíz del proyecto:

```bash
mvn test
```

Compruebe que:

- Maven finaliza con código de salida `0`.
- Todos los escenarios de Cucumber pasan.
- El importe final coincide con el resultado esperado.
- Los pedidos REGULAR quedan sin descuento.
- Los pedidos PREMIUM quedan al 90 % del subtotal.
- Los pedidos VIP quedan al 80 % del subtotal.
- Un tipo de cliente o pago desconocido produce una excepción controlada.
- Un subtotal menor o igual a cero produce `Pedido inválido`.

Ejemplo de escenarios adicionales:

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

**Prueba final obligatoria:**

```bash
mvn test
```

Solo considere terminada la corrección cuando la ejecución final sea exitosa.

---

## 9. Resultado esperado

Después de aplicar todos los pasos:

- `OrderService` coordina el caso de uso sin conocer implementaciones concretas.
- Los descuentos y pagos se agregan mediante nuevas estrategias.
- `calculateTotal` devuelve el valor real después del descuento.
- Las dependencias pueden sustituirse sin modificar el servicio.
- Cucumber parametriza el cliente y el método de pago.
- Cada fase puede comprobarse ejecutando `mvn test` antes de continuar.
