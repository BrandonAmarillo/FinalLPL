# Procesamiento de pedidos — Refactoring por etapas

Este documento registra el proceso de refactoring aplicado al sistema de pedidos. Se distingue entre:

- **Refactoring:** mejorar la estructura interna sin cambiar el comportamiento observable.
- **Extensión funcional:** incorporar comportamientos nuevos, como otros tipos de cliente o métodos de pago.

## 1. Situación inicial

El proyecto procesa pedidos a través de `OrderService`, mientras Cucumber prueba el flujo desde `OrderStepDefinitions`.

En el código inicial:

- `OrderService.process(...)` valida, calcula descuentos, procesa el pago, notifica y persiste.
- Los descuentos se resuelven con condicionales sobre cadenas como `PREMIUM` y `VIP`.
- `CreditCardPayment`, `EmailNotification` y `OrderRepository` se crean dentro del servicio.
- Cucumber fija internamente `REGULAR` y `CREDIT_CARD`.
- `calculateTotal(Order)` devuelve el subtotal sin aplicar el descuento.

La ejecución inicial documentada fue:

```bash
mvn test
```

Resultado:

- Maven finalizó con código de salida `0`.
- 1 escenario Cucumber aprobado.
- El pedido de subtotal 1000 terminó con importe final 1000.

> Esta primera prueba funciona como línea base. Los cambios posteriores deben conservar el comportamiento existente antes de incorporar nuevas funcionalidades.

## 2. Etapa 1: Parametrizar Cucumber

### Problema detectado

Los datos de cliente y método de pago están codificados en `OrderStepDefinitions`. Esto obliga a modificar una prueba para cambiar el caso de uso.

### Principio SOLID relacionado

- **OCP:** el sistema no está preparado para expresar fácilmente nuevos casos mediante datos configurables.
- **DIP:** las pruebas están acopladas a valores fijos en lugar de recibirlos desde el escenario.

### Refactoring aplicado

Se actualiza el escenario Gherkin para recibir los datos como parámetros:

```gherkin
Scenario: Procesar un pedido correctamente
  Given un pedido con un subtotal de 1000
  And el cliente es REGULAR
  And el método de pago es CREDIT_CARD
  When proceso el pedido
  Then el pedido debe ser aprobado
  And el importe final debe ser 1000
```

Los pasos guardan `customerType` y `paymentType`, y los pasan a `OrderService` durante la ejecución.

### Resultado

Cucumber deja de contener valores fijos dentro de `procesoElPedido()` y puede representar distintos tipos de cliente y pago.

### Prueba

```bash
mvn test
```

Debe continuar aprobándose el escenario REGULAR con tarjeta de crédito.

## 3. Etapa 2: Extraer las estrategias de descuento

### Problema detectado

`OrderService` utiliza condicionales para aplicar descuentos según el tipo de cliente:

```java
if (customerType.equals("PREMIUM")) {
    // 10 % de descuento
} else if (customerType.equals("VIP")) {
    // 20 % de descuento
}
```

Agregar GOLD u otro cliente exigiría modificar esta clase.

### Principio SOLID relacionado

- **OCP:** el cálculo debe poder ampliarse sin modificar el código existente.
- **SRP:** el cálculo de descuentos no debería formar parte de todas las responsabilidades del servicio.

### Refactoring aplicado

Se introduce una interfaz pequeña `DiscountPolicy` y una clase Strategy por tipo de cliente:

| Clase | Comportamiento |
|---|---|
| `RegularDiscount` | Devuelve el subtotal sin descuento. |
| `PremiumDiscount` | Devuelve el 90 % del subtotal. |
| `VipDiscount` | Devuelve el 80 % del subtotal. |

La selección se realiza buscando una política que soporte el tipo recibido. `OrderService` ya no contiene condicionales de tipos de cliente.

### Resultado

Los porcentajes quedan encapsulados en clases independientes y pueden sustituirse o agregarse sin modificar las políticas existentes.

### Prueba

```bash
mvn test
```

Al extender la funcionalidad, se deben agregar escenarios para PREMIUM y VIP:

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

## 4. Etapa 3: Desacoplar el medio de pago

### Problema detectado

`OrderService` conoce y crea directamente `CreditCardPayment`. Además, el método de pago se controla mediante una cadena y una comprobación propia.

### Principio SOLID relacionado

- **DIP:** el servicio depende de una implementación concreta en lugar de una abstracción.
- **OCP:** agregar otro medio de pago requiere cambiar el servicio.

### Refactoring aplicado

Se adapta `CreditCardPayment` a una interfaz `PaymentProcessor`:

- `supports(String paymentType)` indica si la estrategia puede procesar el método recibido.
- `pay(double total)` ejecuta el pago.

El servicio busca el procesador compatible con el tipo solicitado y utiliza el contrato, sin instanciar el medio de pago directamente.

### Resultado

Agregar otro procesador, como PayPal, requiere una nueva implementación, no una modificación de `OrderService`.

### Prueba

```bash
mvn test
```

El escenario con `CREDIT_CARD` debe aprobarse después del desacoplamiento.

## 5. Etapa 4: Separar notificaciones y persistencia

### Problema detectado

El proceso combina notificar al usuario y guardar el pedido con la coordinación principal. Además, `EmailNotification` y `OrderRepository` son dependencias concretas creadas dentro del servicio.

### Principios SOLID relacionados

- **SRP:** las operaciones de notificación y persistencia tienen responsabilidades independientes.
- **DIP:** el servicio debería depender de contratos, no de detalles concretos.
- **ISP:** conviene usar interfaces pequeñas y específicas, no una interfaz general con muchos métodos.

### Refactoring aplicado

Se crean contratos separados:

- `Notifier.send(String message)` para enviar mensajes.
- `OrderStore.save(Order order)` para persistir pedidos.

`EmailNotification` implementa `Notifier` y `OrderRepository` implementa `OrderStore`. Estas implementaciones se reciben desde el constructor de `OrderService`.

### Resultado

El servicio puede reemplazar el canal de notificación o el mecanismo de persistencia sin cambiar su flujo de coordinación.

### Prueba

```bash
mvn test
```

Las pruebas deben seguir aprobándose con las implementaciones reales de correo y repositorio.

## 6. Etapa 5: Reducir `OrderService` a la coordinación del caso de uso

### Problema detectado

Después de extraer descuentos, pagos, notificaciones y persistencia, `OrderService` todavía necesita una estructura clara que preserve un único flujo:

1. Validar el pedido.
2. Seleccionar y aplicar la estrategia de descuento.
3. Seleccionar y ejecutar el pago.
4. Notificar.
5. Persistir.

### Principio SOLID relacionado

- **SRP:** `OrderService` conserva únicamente la coordinación del caso de uso.
- **DIP:** todas las operaciones variables llegan mediante abstracciones.

### Refactoring aplicado

Se modifica `calculateTotal` para recibir el tipo de cliente:

```java
public double calculateTotal(Order order, String customerType)
```

El flujo final usa búsqueda de estrategias y validación centralizada:

```java
private void validate(Order order) {
    if (order == null || order.getSubtotal() <= 0) {
        throw new IllegalArgumentException("Pedido inválido");
    }
}
```

Las excepciones deben informar un cliente, pago o pedido inválido, según corresponda.

### Resultado

`OrderService` no crea ni conoce las implementaciones concretas. Las listas de estrategias y las dependencias secundarias se configuran fuera del servicio.

### Prueba

```bash
mvn test
```

La composición de dependencias puede realizarse en `OrderStepDefinitions` hasta contar con un contenedor de inyección real.

## 7. Configuración de dependencias en Cucumber

En el paso de composición se crean explícitamente:

- `RegularDiscount`, `PremiumDiscount` y `VipDiscount`.
- `CreditCardPayment`.
- `EmailNotification`.
- `OrderRepository`.

Estas instancias se pasan al constructor de `OrderService`. Esta configuración pertenece a Cucumber porque no existe un contenedor de dependencias en el proyecto actual.

## 8. Resultado final esperado

Después de completar el refactoring:

- `OrderService` coordina el caso de uso sin conocer implementaciones concretas.
- Los descuentos y pagos usan el patrón Strategy.
- Las dependencias se inyectan mediante constructor.
- `calculateTotal` devuelve el importe después del descuento.
- Cucumber parametriza el cliente y el método de pago.
- Los contratos nuevos permiten sustituir servicios sin modificar el flujo principal.

### Principios SOLID y patrones utilizados

| Elemento | Principio o patrón |
|---|---|
| Estrategias de descuento | Strategy y OCP |
| Estrategias de pago | Strategy, OCP y DIP |
| Contratos pequeños | ISP |
| Dependencias por constructor | DIP |
| Clase de coordinación | SRP |

### Reglas funcionales

- `REGULAR`: sin descuento.
- `PREMIUM`: 90 % del subtotal.
- `VIP`: 80 % del subtotal.
- Un pago con importe mayor que cero debe aprobarse con `CREDIT_CARD`.
- Un tipo de cliente o método de pago desconocido debe lanzar una excepción controlada.
- Un subtotal menor o igual a cero debe lanzar `Pedido inválido`.

## 9. Verificación funcional final

Desde la raíz del proyecto:

```bash
mvn test
```

La corrección debe considerarse terminada únicamente si:

- Maven finaliza con código de salida `0`.
- Todos los escenarios Cucumber pasan.
- Los importes coinciden con los descuentos esperados.
- No quedan condicionales por tipo de cliente dentro de `OrderService`.
- `OrderService` no crea implementaciones concretas con `new`.
- Las validaciones y errores quedan documentados y controlados.
