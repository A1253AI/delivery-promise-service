package com.supermart.delivery.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

public record Carrier(String carrierId, String name, Set<DayOfWeek> workingDays, Set<LocalDate> holidays) {

    /** True if the carrier picks up and delivers on this date. */
    public boolean worksOn(LocalDate date) {
        return workingDays.contains(date.getDayOfWeek()) && !holidays.contains(date);
    }
}
