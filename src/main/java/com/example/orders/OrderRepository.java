package com.example.orders;

/**
 * OrderRepository
 */
public class OrderRepository {

    public void save(Order order) {
        if (order == null) {
            throw new IllegalArgumentException("Pedido inválido");
        }

        System.out.println("Pedido guardado: " + order.getSubtotal());
    }

}
