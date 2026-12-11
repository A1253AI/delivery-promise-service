package com.supermart.delivery.api;

import com.supermart.delivery.domain.DeliveryPromise;

import java.util.List;

public record SearchImpressionResponse(String impressionId, List<DeliveryPromise> results) {
}
