package com.example.orders.services;

import com.example.orders.models.CreditCardPayment;
import com.example.orders.models.EmailNotification;
import com.example.orders.models.Order;
import com.example.orders.repository.OrderRepository;

public class OrderService {

    public double calculateTotal(Order order) {
        return order.getSubtotal();
    }

    public boolean process(Order order, String customerType,
                          String paymentType) {

        // SRP: validación
        if (order == null || order.getSubtotal() <= 0) {
            throw new IllegalArgumentException("Pedido inválido");
        }

        // OCP: descuentos mediante condicionales
        double total = order.getSubtotal();

        if (customerType.equals("PREMIUM")) {
            total = total * 0.90;
        } else if (customerType.equals("VIP")) {
            total = total * 0.80;
        }

        // DIP: dependencia de implementaciones concretas
        CreditCardPayment payment = new CreditCardPayment();

        if (paymentType.equals("CREDIT_CARD")) {
            if (!payment.pay(total)) {
                return false;
            }
        }

        // SRP: notificación
        EmailNotification notification =
                new EmailNotification();

        notification.send("Pedido procesado");

        // SRP: persistencia
        OrderRepository repository = new OrderRepository();

        repository.save(order);

        return true;
    }

}