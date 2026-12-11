package com.supermart.delivery.cache;

import com.supermart.delivery.domain.Carrier;
import com.supermart.delivery.domain.CarrierLane;
import com.supermart.delivery.domain.FulfillmentCenter;
import com.supermart.delivery.domain.Seller;
import com.supermart.delivery.domain.ServiceLevel;
import com.supermart.delivery.domain.ZipInfo;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Read-only reference data the promise engine needs on the hot path.
 * The prototype serves it from memory; a Redis-backed implementation can replace it behind this interface.
 */
public interface ReferenceDataCache {

    Optional<ZipInfo> zip(String zip);

    Collection<FulfillmentCenter> fulfillmentCenters();

    Optional<Carrier> carrier(String carrierId);

    List<CarrierLane> lanes(String fcId, String destZip3, ServiceLevel serviceLevel);

    Optional<Seller> seller(String sellerId);

    int availableQty(String itemId, String sellerId, String fcId);
}
