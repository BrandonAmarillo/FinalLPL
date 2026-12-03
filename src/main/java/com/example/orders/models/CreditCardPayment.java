package com.example.orders.models;

public class CreditCardPayment {

    public boolean pay(double total) {
        return total > 0;
    }

}
