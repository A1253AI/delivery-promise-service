package com.supermart.delivery.promise;

import com.supermart.delivery.domain.Carrier;
import com.supermart.delivery.domain.CarrierLane;
import com.supermart.delivery.domain.FulfillmentCenter;
import com.supermart.delivery.domain.ServiceLevel;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 2026-12-10 is a Thursday. DFW is America/Chicago (UTC-6 in December). */
class DeliveryDateCalculatorTest {

    private final DeliveryDateCalculator calc = new DeliveryDateCalculator();

    private static final FulfillmentCenter DFW = fc(0);
    private static final Carrier COURIER = carrier(EnumSet.allOf(DayOfWeek.class));
    private static final Carrier MON_SAT = carrier(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY));
    private static final Carrier MON_FRI = carrier(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

    private static final Instant THU_0900_CT = Instant.parse("2026-12-10T15:00:00Z");
    private static final Instant THU_1300_CT = Instant.parse("2026-12-10T19:00:00Z");
    private static final Instant THU_1800_CT = Instant.parse("2026-12-11T00:00:00Z");

    @Test
    void sameDayBeforeCutoffDeliversToday() {
        Quote q = calc.quote(DFW, COURIER, lane(ServiceLevel.SAME_DAY, 0), THU_0900_CT).orElseThrow();
        assertThat(q.deliverBy()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(q.orderBy().toInstant()).isEqualTo(Instant.parse("2026-12-10T18:00:00Z"));
    }

    @Test
    void sameDayAfterCutoffIsNotOffered() {
        assertThat(calc.quote(DFW, COURIER, lane(ServiceLevel.SAME_DAY, 0), THU_1300_CT)).isEmpty();
    }

    @Test
    void sameDayNotOfferedOnCourierHoliday() {
        Instant christmasMorning = Instant.parse("2026-12-25T15:00:00Z");
        assertThat(calc.quote(DFW, COURIER, lane(ServiceLevel.SAME_DAY, 0), christmasMorning)).isEmpty();
    }

    @Test
    void standardTwoDaysWithSaturdayDelivery() {
        Quote q = standard(DFW, MON_SAT, 2, THU_0900_CT);
        assertThat(q.shipDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(q.deliverBy()).isEqualTo(LocalDate.of(2026, 12, 12)); // Sat
    }

    @Test
    void standardTwoDaysWeekdayCarrierSkipsWeekend() {
        assertThat(standard(DFW, MON_FRI, 2, THU_0900_CT).deliverBy()).isEqualTo(LocalDate.of(2026, 12, 14)); // Mon
    }

    @Test
    void standardAfterCutoffShipsNextDay() {
        Quote q = standard(DFW, MON_SAT, 2, THU_1800_CT);
        assertThat(q.shipDate()).isEqualTo(LocalDate.of(2026, 12, 11));     // Fri
        assertThat(q.deliverBy()).isEqualTo(LocalDate.of(2026, 12, 14));    // Sat=1, Sun skipped, Mon=2
        assertThat(q.orderBy().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 11));
    }

    @Test
    void standardSkipsHolidays() {
        Instant wed0900 = Instant.parse("2026-12-23T15:00:00Z");
        // Thu 24 = 1, Fri 25 holiday, Sat 26 = 2
        assertThat(standard(DFW, MON_SAT, 2, wed0900).deliverBy()).isEqualTo(LocalDate.of(2026, 12, 26));
    }

    @Test
    void orderOnSundayReleasesMonday() {
        Instant sun0900 = Instant.parse("2026-12-13T15:00:00Z");
        Quote q = standard(DFW, MON_SAT, 2, sun0900);
        assertThat(q.shipDate()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(q.deliverBy()).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    void processingDaysDelayShipment() {
        Quote q = standard(fc(1), MON_SAT, 2, THU_0900_CT);
        assertThat(q.shipDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(q.deliverBy()).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void messages() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        assertThat(DeliveryPromiseService.message(today, today, 125)).isEqualTo("Get it today - order within 2 hrs 5 mins");
        assertThat(DeliveryPromiseService.message(today, today, 180)).isEqualTo("Get it today - order within 3 hrs");
        assertThat(DeliveryPromiseService.message(today, today.plusDays(1), 45)).isEqualTo("Get it tomorrow - order within 45 mins");
        assertThat(DeliveryPromiseService.message(today, today.plusDays(4), 3000)).isEqualTo("Arrives Mon, Dec 14");
    }

    private Quote standard(FulfillmentCenter fc, Carrier carrier, int transitDays, Instant now) {
        Optional<Quote> q = calc.quote(fc, carrier, lane(ServiceLevel.STANDARD, transitDays), now);
        return q.orElseThrow();
    }

    private static FulfillmentCenter fc(int processingDays) {
        return new FulfillmentCenter("DFW1", "Dallas", "75261", 32.9, -97.04, "America/Chicago",
                LocalTime.of(12, 0), LocalTime.of(17, 0), processingDays, true);
    }

    private static Carrier carrier(Set<DayOfWeek> days) {
        return new Carrier("C", "Carrier", days, Set.of(LocalDate.of(2026, 12, 25)));
    }

    private static CarrierLane lane(ServiceLevel level, int transitDays) {
        return new CarrierLane("C", "DFW1", "752", level, transitDays, BigDecimal.ONE);
    }
}
