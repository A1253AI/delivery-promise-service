package com.supermart.delivery.domain;

public record InventoryRecord(String itemId, String sellerId, String fcId, int availableQty) {
}
