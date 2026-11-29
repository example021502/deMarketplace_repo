package com.demarket.payment;

import java.util.UUID;

/** Published (inside the payment transaction) when a payment is confirmed. Subscriptions/promotions activate on it. */
public record PaymentSucceededEvent(UUID paymentId, Payment.Purpose purpose, UUID subjectId, UUID payerId) {}
