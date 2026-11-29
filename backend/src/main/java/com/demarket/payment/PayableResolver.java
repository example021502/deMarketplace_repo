package com.demarket.payment;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Tells the payment module what a "thing to pay for" costs. Amounts ALWAYS come from the server side
 * (order price, plan price, promotion package price) and are never accepted from the client.
 * Each module that sells something (orders, subscriptions, promotions) contributes one resolver.
 */
public interface PayableResolver {

    record Payable(BigDecimal amount, Long currencyId, Long countryId, String description, UUID orderId) {}

    Payment.Purpose purpose();

    /** Validates that {@code payerId} may pay for {@code subjectId} right now and returns the price. */
    Payable resolve(UUID subjectId, UUID payerId);
}
