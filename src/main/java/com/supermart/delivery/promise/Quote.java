package com.supermart.delivery.promise;

import java.time.LocalDate;
import java.time.ZonedDateTime;

/** Dates for one FC + carrier lane, as computed by {@link DeliveryDateCalculator}. */
public record Quote(LocalDate shipDate, LocalDate deliverBy, ZonedDateTime orderBy) {
}
