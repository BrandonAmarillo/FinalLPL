package com.example.orders.models;

/**
 * CreditCardPayment
 */
public class CreditCardPayment {

    public boolean pay(double total) {
        return total > 0;
    }

}
