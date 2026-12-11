package com.supermart.delivery.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supermart.delivery.domain.Carrier;
import com.supermart.delivery.domain.CarrierLane;
import com.supermart.delivery.domain.FulfillmentCenter;
import com.supermart.delivery.domain.InventoryRecord;
import com.supermart.delivery.domain.Seller;
import com.supermart.delivery.domain.ServiceLevel;
import com.supermart.delivery.domain.ZipInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Loads mock reference data from classpath JSON at startup and serves it from memory. */
@Component
public class InMemoryReferenceDataCache implements ReferenceDataCache {

    private static final Logger log = LoggerFactory.getLogger(InMemoryReferenceDataCache.class);

    private final Map<String, ZipInfo> zips;
    private final Map<String, FulfillmentCenter> fcs;
    private final Map<String, Carrier> carriers;
    private final Map<String, List<CarrierLane>> lanes;
    private final Map<String, Seller> sellers;
    private final Map<String, Integer> inventory;

    public InMemoryReferenceDataCache(ObjectMapper mapper) {
        List<ZipInfo> zipList = SeedData.read(mapper, "data/zips.json", new TypeReference<>() {});
        List<FulfillmentCenter> fcList = SeedData.read(mapper, "data/fulfillment-centers.json", new TypeReference<>() {});
        List<Carrier> carrierList = SeedData.read(mapper, "data/carriers.json", new TypeReference<>() {});
        List<CarrierLane> laneList = SeedData.read(mapper, "data/carrier-lanes.json", new TypeReference<>() {});
        List<Seller> sellerList = SeedData.read(mapper, "data/sellers.json", new TypeReference<>() {});
        List<InventoryRecord> inventoryList = SeedData.read(mapper, "data/inventory.json", new TypeReference<>() {});

        this.zips = index(zipList, ZipInfo::zip);
        this.fcs = index(fcList, FulfillmentCenter::fcId);
        this.carriers = index(carrierList, Carrier::carrierId);
        this.sellers = index(sellerList, Seller::sellerId);
        this.lanes = laneList.stream().collect(Collectors.groupingBy(
                l -> laneKey(l.fcId(), l.destZip3(), l.serviceLevel())));
        this.inventory = inventoryList.stream().collect(Collectors.toMap(
                r -> inventoryKey(r.itemId(), r.sellerId(), r.fcId()), InventoryRecord::availableQty));

        log.info("Reference cache loaded: {} zips, {} FCs, {} carriers, {} lanes, {} sellers, {} inventory rows",
                zips.size(), fcs.size(), carriers.size(), laneList.size(), sellers.size(), inventory.size());
    }

    @Override
    public Optional<ZipInfo> zip(String zip) {
        return Optional.ofNullable(zips.get(zip));
    }

    @Override
    public Collection<FulfillmentCenter> fulfillmentCenters() {
        return fcs.values();
    }

    @Override
    public Optional<Carrier> carrier(String carrierId) {
        return Optional.ofNullable(carriers.get(carrierId));
    }

    @Override
    public List<CarrierLane> lanes(String fcId, String destZip3, ServiceLevel serviceLevel) {
        return lanes.getOrDefault(laneKey(fcId, destZip3, serviceLevel), List.of());
    }

    @Override
    public Optional<Seller> seller(String sellerId) {
        return Optional.ofNullable(sellers.get(sellerId));
    }

    @Override
    public int availableQty(String itemId, String sellerId, String fcId) {
        return inventory.getOrDefault(inventoryKey(itemId, sellerId, fcId), 0);
    }

    private static <T> Map<String, T> index(List<T> rows, Function<T, String> key) {
        return rows.stream().collect(Collectors.toUnmodifiableMap(key, Function.identity()));
    }

    private static String laneKey(String fcId, String zip3, ServiceLevel level) {
        return fcId + "|" + zip3 + "|" + level;
    }

    private static String inventoryKey(String itemId, String sellerId, String fcId) {
        return itemId + "|" + sellerId + "|" + fcId;
    }
}
