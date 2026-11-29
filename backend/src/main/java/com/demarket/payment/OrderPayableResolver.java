package com.demarket.payment;

import com.demarket.common.exception.ApiException;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.order.Order;
import com.demarket.order.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
@Transactional(readOnly = true)
public class OrderPayableResolver implements PayableResolver {

    private final OrderRepository orders;
    private final ListingRepository listings;

    public OrderPayableResolver(OrderRepository orders, ListingRepository listings) {
        this.orders = orders;
        this.listings = listings;
    }

    @Override
    public Payment.Purpose purpose() {
        return Payment.Purpose.ORDER;
    }

    @Override
    public Payable resolve(UUID orderId, UUID payerId) {
        Order o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (!o.getBuyerId().equals(payerId)) throw ApiException.notFound("Order not found.");
        if (o.getOrderStatus() != Order.Status.CONFIRMED) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "The seller must accept the order before you can pay.");
        }
        Long countryId = listings.findById(o.getListingId()).map(l -> l.getCountryId()).orElse(null);
        return new Payable(o.getAgreedPrice(), o.getCurrencyId(), countryId, "deMarket order " + o.getId(), o.getId());
    }
}
