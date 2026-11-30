package com.example.orders.models;

public class Order {
    private double subtotal;

    public Order() { }
    public Order(double subtotal) { 
        this.subtotal = subtotal;
    }

    public double getSubtotal() {
        return subtotal;
    }
}
