package com.supermart.delivery.domain;

import java.util.List;

/**
 * @param firstParty Supermart-owned stock, which can ship from any FC
 * @param fcIds      FCs a marketplace seller is enrolled in; ignored for first party
 */
public record Seller(String sellerId, String name, boolean firstParty, List<String> fcIds) {

    public boolean canShipFrom(String fcId) {
        return firstParty || (fcIds != null && fcIds.contains(fcId));
    }
}
