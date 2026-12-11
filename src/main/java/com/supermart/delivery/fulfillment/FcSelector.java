package com.supermart.delivery.fulfillment;

import com.supermart.delivery.cache.ReferenceDataCache;
import com.supermart.delivery.domain.FulfillmentCenter;
import com.supermart.delivery.domain.Seller;
import com.supermart.delivery.domain.ZipInfo;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/** Finds FCs that can fulfil an order: active, open to the seller, holding enough stock, nearest first. */
@Component
public class FcSelector {

    private final ReferenceDataCache cache;

    public FcSelector(ReferenceDataCache cache) {
        this.cache = cache;
    }

    public List<CandidateFc> stockedCandidates(Seller seller, String itemId, int qty, ZipInfo destination) {
        return cache.fulfillmentCenters().stream()
                .filter(FulfillmentCenter::active)
                .filter(fc -> seller.canShipFrom(fc.fcId()))
                .filter(fc -> cache.availableQty(itemId, seller.sellerId(), fc.fcId()) >= qty)
                .map(fc -> new CandidateFc(fc, Geo.miles(destination.lat(), destination.lon(), fc.lat(), fc.lon())))
                .sorted(Comparator.comparingDouble(CandidateFc::distanceMiles))
                .toList();
    }
}
