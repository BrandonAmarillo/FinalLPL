package com.example.orders;

import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;
import io.cucumber.java.en.Then;

import static org.junit.jupiter.api.Assertions.*;


public class OrderStepDefinitions {

    private OrderService orderService;
    private Order order;
    private boolean approved;
    private double finalAmount;

    @Given("un pedido con un subtotal de {int}")
    public void unPedidoConSubtotal(int subtotal) {
        orderService = new OrderService();
        order = new Order(subtotal);
    }
    // Problema con el método process debido a que los datos están hardcodeados y esto inclumple, 
    // según Uncle Bob en el libro Clean Code, la regla de que los métodos deben recibir todos los 
    // datos necesarios para su ejecución a través de parámetros, en lugar de depender de valores internos o hardcodeados.
    @When("proceso el pedido")
    public void procesoElPedido() {
        finalAmount = orderService.calculateTotal(order);
        approved = orderService.process(order, "REGULAR", "CREDIT_CARD");
    }

    @Then("el pedido debe ser aprobado")
    public void elPedidoDebeSerAprobado() {
        assertTrue(approved);
    }

    @And("el importe final debe ser {int}")
    public void elImporteFinalDebeSer(int expectedAmount) {
        assertEquals(expectedAmount, finalAmount);
    }
}

