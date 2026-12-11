package com.supermart.delivery.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * One promise shown to the shopper.
 *
 * @param orderBy            order before this moment to get this deliverBy date
 * @param orderWithinMinutes minutes from evaluation time until orderBy
 * @param message            shopper-facing text, e.g. "Get it today - order within 2 hrs 5 mins"
 */
public record DeliveryOption(
        ServiceLevel serviceLevel,
        LocalDate deliverBy,
        LocalDate shipDate,
        OffsetDateTime orderBy,
        long orderWithinMinutes,
        String message,
        String fcId,
        double fcDistanceMiles,
        String carrierId,
        String carrierName,
        int transitDays,
        BigDecimal shippingCost) {
}
