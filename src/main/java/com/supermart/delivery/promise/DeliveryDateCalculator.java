package com.supermart.delivery.promise;

import com.supermart.delivery.domain.Carrier;
import com.supermart.delivery.domain.CarrierLane;
import com.supermart.delivery.domain.FulfillmentCenter;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Pure date math, no I/O. All cutoffs are in the FC's local time.
 *
 * <pre>
 * SAME_DAY : before same-day cutoff and the courier works today  -> deliver today, else not offered
 * STANDARD : release = today if before standard cutoff, else the next day; rolled forward to a carrier working day
 *            ship    = release + FC processing days   (carrier working days)
 *            deliver = ship    + lane transit days    (carrier working days, skipping weekends/holidays)
 * </pre>
 */
@Component
public class DeliveryDateCalculator {

    public Optional<Quote> quote(FulfillmentCenter fc, Carrier carrier, CarrierLane lane, Instant now) {
        ZonedDateTime local = now.atZone(ZoneId.of(fc.timezone()));
        return switch (lane.serviceLevel()) {
            case SAME_DAY -> sameDay(fc, carrier, local);
            case STANDARD -> Optional.of(standard(fc, carrier, lane, local));
        };
    }

    private Optional<Quote> sameDay(FulfillmentCenter fc, Carrier carrier, ZonedDateTime local) {
        LocalDate today = local.toLocalDate();
        if (!local.toLocalTime().isBefore(fc.sameDayCutoff()) || !carrier.worksOn(today)) {
            return Optional.empty();
        }
        ZonedDateTime orderBy = today.atTime(fc.sameDayCutoff()).atZone(local.getZone());
        return Optional.of(new Quote(today, today, orderBy));
    }

    private Quote standard(FulfillmentCenter fc, Carrier carrier, CarrierLane lane, ZonedDateTime local) {
        LocalDate today = local.toLocalDate();
        LocalDate release = local.toLocalTime().isBefore(fc.standardCutoff()) ? today : today.plusDays(1);
        release = onOrAfterWorkingDay(carrier, release);

        LocalDate ship = addWorkingDays(carrier, release, fc.processingDays());
        LocalDate deliver = addWorkingDays(carrier, ship, lane.transitDays());
        ZonedDateTime orderBy = release.atTime(fc.standardCutoff()).atZone(local.getZone());
        return new Quote(ship, deliver, orderBy);
    }

    static LocalDate onOrAfterWorkingDay(Carrier carrier, LocalDate date) {
        LocalDate d = date;
        while (!carrier.worksOn(d)) {
            d = d.plusDays(1);
        }
        return d;
    }

    static LocalDate addWorkingDays(Carrier carrier, LocalDate start, int days) {
        LocalDate d = start;
        int added = 0;
        while (added < days) {
            d = d.plusDays(1);
            if (carrier.worksOn(d)) {
                added++;
            }
        }
        return d;
    }
}
