package com.supermart.delivery.events;

import com.supermart.delivery.domain.DeliveryPromise;
import com.supermart.delivery.domain.ServiceLevel;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Payload on topic delivery-promise-shown, keyed by itemId. */
public record DeliveryPromiseShownEvent(
        String eventId,
        Instant occurredAt,
        String source,
        String impressionId,
        String query,
        String sessionId,
        String itemId,
        String sellerId,
        String customerZip,
        int qty,
        boolean eligible,
        List<String> eligibilityNotes,
        List<ShownOption> options) {

    public record ShownOption(ServiceLevel serviceLevel, LocalDate deliverBy, String fcId, String carrierId,
                              BigDecimal shippingCost) {
    }

    public static DeliveryPromiseShownEvent of(DeliveryPromise p, ImpressionContext ctx, Instant occurredAt) {
        List<ShownOption> shown = p.options().stream()
                .map(o -> new ShownOption(o.serviceLevel(), o.deliverBy(), o.fcId(), o.carrierId(), o.shippingCost()))
                .toList();
        return new DeliveryPromiseShownEvent(UUID.randomUUID().toString(), occurredAt, ctx.source(),
                ctx.impressionId(), ctx.query(), ctx.sessionId(), p.itemId(), p.sellerId(), p.zip(), p.qty(),
                p.eligible(), p.eligibilityNotes(), shown);
    }
}
