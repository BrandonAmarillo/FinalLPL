Feature: Procesamiento de pedidos

  Scenario: Procesar un pedido correctamente
    Given un pedido con un subtotal de 1000
    When proceso el pedido
    Then el pedido debe ser aprobado
    And el importe final debe ser 1000
