package com.supermart.delivery.domain;

import java.time.Instant;
import java.util.List;

public record DeliveryPromise(
        String itemId,
        String sellerId,
        String zip,
        int qty,
        boolean eligible,
        List<String> eligibilityNotes,
        Instant evaluatedAt,
        List<DeliveryOption> options,
        List<UnavailableOption> unavailable) {

    public static DeliveryPromise ineligible(String itemId, String sellerId, String zip, int qty,
                                             Instant evaluatedAt, List<String> notes) {
        return new DeliveryPromise(itemId, sellerId, zip, qty, false, notes, evaluatedAt, List.of(), List.of());
    }
}
