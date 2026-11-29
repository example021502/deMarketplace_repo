package com.demarket.delivery;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Courier Provider Interface (spec 6.4). Courier companies with an API get their own adapter bean
 * (code = partner_code); manual couriers and seller-arranged delivery use {@link ManualCourierGateway}.
 */
public interface CourierGateway {

    record Quote(BigDecimal fee, int estimatedDays, boolean negotiated) {}

    /** The partner code this adapter serves, or "manual" for the default adapter. */
    String code();

    Quote quote(DeliveryPartner partner, double distanceKm);

    /** Books the pick-up and returns the tracking reference. */
    String book(DeliveryPartner partner, DeliveryOrder delivery);

    void cancel(DeliveryPartner partner, DeliveryOrder delivery);

    static BigDecimal feeFor(DeliveryPartner partner, double distanceKm) {
        return partner.getBaseFee().add(partner.getPerKmFee().multiply(BigDecimal.valueOf(distanceKm))).setScale(2, RoundingMode.HALF_UP);
    }
}
