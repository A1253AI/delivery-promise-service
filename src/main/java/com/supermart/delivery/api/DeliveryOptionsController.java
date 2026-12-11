package com.supermart.delivery.api;

import com.supermart.delivery.domain.DeliveryPromise;
import com.supermart.delivery.events.ImpressionContext;
import com.supermart.delivery.events.PromiseEventPublisher;
import com.supermart.delivery.promise.DeliveryPromiseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class DeliveryOptionsController {

    private final DeliveryPromiseService promiseService;
    private final PromiseEventPublisher publisher;

    public DeliveryOptionsController(DeliveryPromiseService promiseService, PromiseEventPublisher publisher) {
        this.promiseService = promiseService;
        this.publisher = publisher;
    }

    /** Delivery options for a single item. Publishes one delivery-promise-shown event. */
    @GetMapping("/delivery-options")
    public DeliveryPromise deliveryOptions(
            @RequestParam @NotBlank String itemId,
            @RequestParam @NotBlank String sellerId,
            @RequestParam @Pattern(regexp = "\\d{5}") String zip,
            @RequestParam(defaultValue = "1") @Min(1) @Max(99) int qty,
            @RequestParam(defaultValue = "DIRECT") String source,
            @RequestParam(required = false) Instant asOf) {
        DeliveryPromise promise = promiseService.promise(itemId, sellerId, zip, qty, asOf);
        publisher.publishShown(promise, new ImpressionContext(source, UUID.randomUUID().toString(), null, null));
        return promise;
    }

    /**
     * Simulates a search results page (e.g. Google Shopping) showing several Supermart products to one shopper.
     * Returns a promise per item and publishes one event per item, all sharing an impressionId.
     */
    @PostMapping("/search-impressions")
    public SearchImpressionResponse searchImpression(@Valid @RequestBody SearchImpressionRequest request) {
        String impressionId = UUID.randomUUID().toString();
        ImpressionContext ctx = new ImpressionContext(request.source(), impressionId, request.query(), request.sessionId());
        List<DeliveryPromise> results = request.items().stream()
                .map(item -> {
                    int qty = item.qty() == null ? 1 : item.qty();
                    DeliveryPromise promise = promiseService.promise(item.itemId(), item.sellerId(), request.zip(), qty, request.asOf());
                    publisher.publishShown(promise, ctx);
                    return promise;
                })
                .toList();
        return new SearchImpressionResponse(impressionId, results);
    }
}
