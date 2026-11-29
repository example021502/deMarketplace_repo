package com.demarket.delivery;

import org.springframework.stereotype.Component;

import java.util.UUID;

/** Manual dispatch: fees come from the partner's configured tariff and status updates are entered by staff or the seller. */
@Component
public class ManualCourierGateway implements CourierGateway {

    @Override
    public String code() {
        return "manual";
    }

    @Override
    public Quote quote(DeliveryPartner partner, double distanceKm) {
        if (partner.isSellerArranged()) return new Quote(java.math.BigDecimal.ZERO, 1, true);
        return new Quote(CourierGateway.feeFor(partner, distanceKm), distanceKm > 150 ? 3 : 1, false);
    }

    @Override
    public String book(DeliveryPartner partner, DeliveryOrder delivery) {
        return "DMD-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    @Override
    public void cancel(DeliveryPartner partner, DeliveryOrder delivery) {
        // nothing to call - cancellation is recorded locally
    }
}
