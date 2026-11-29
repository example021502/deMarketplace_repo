package com.demarket.delivery;

import com.demarket.common.util.GeoUtils;
import com.demarket.delivery.DeliveryOrder.Status;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class DeliveryStatusTest {

    @Test
    void happyPathCanBeFollowedToDelivery() {
        Status[] path = {Status.REQUESTED, Status.QUOTED, Status.CONFIRMED, Status.AWAITING_COLLECTION, Status.COLLECTED,
                Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.DELIVERED};
        for (int i = 0; i < path.length - 1; i++) {
            assertThat(path[i].canMoveTo(path[i + 1])).as("%s -> %s", path[i], path[i + 1]).isTrue();
        }
    }

    @Test
    void stepsCannotBeSkippedOrReversed() {
        assertThat(Status.QUOTED.canMoveTo(Status.DELIVERED)).isFalse();
        assertThat(Status.CONFIRMED.canMoveTo(Status.IN_TRANSIT)).isFalse();
        assertThat(Status.DELIVERED.canMoveTo(Status.IN_TRANSIT)).isFalse();
        assertThat(Status.COLLECTED.canMoveTo(Status.CONFIRMED)).isFalse();
    }

    @Test
    void cancellationOnlyBeforeThePackageIsCollected() {
        assertThat(Status.CONFIRMED.canMoveTo(Status.CANCELLED)).isTrue();
        assertThat(Status.AWAITING_COLLECTION.canMoveTo(Status.CANCELLED)).isTrue();
        assertThat(Status.COLLECTED.canMoveTo(Status.CANCELLED)).isFalse();
        assertThat(Status.IN_TRANSIT.canMoveTo(Status.CANCELLED)).isFalse();
    }

    @Test
    void deliveredItemsCanOnlyBeDisputed() {
        assertThat(Status.DELIVERED.canMoveTo(Status.DISPUTED)).isTrue();
        assertThat(Status.DELIVERED.canMoveTo(Status.CANCELLED)).isFalse();
    }

    @Test
    void haversineMatchesAKnownDistance() {
        // Harare to Bulawayo is about 366 km in a straight line
        double km = GeoUtils.haversineKm(-17.8292, 31.0522, -20.1325, 28.6265);
        assertThat(km).isCloseTo(366, within(30.0));
        assertThat(GeoUtils.haversineKm(1, 1, 1, 1)).isZero();
    }
}
