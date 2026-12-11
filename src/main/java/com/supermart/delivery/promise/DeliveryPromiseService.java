package com.supermart.delivery.promise;

import com.supermart.delivery.cache.ReferenceDataCache;
import com.supermart.delivery.domain.Carrier;
import com.supermart.delivery.domain.CarrierLane;
import com.supermart.delivery.domain.DeliveryOption;
import com.supermart.delivery.domain.DeliveryPromise;
import com.supermart.delivery.domain.EligibilityResult;
import com.supermart.delivery.domain.Seller;
import com.supermart.delivery.domain.ServiceLevel;
import com.supermart.delivery.domain.UnavailableOption;
import com.supermart.delivery.domain.ZipInfo;
import com.supermart.delivery.eligibility.EligibilityClient;
import com.supermart.delivery.fulfillment.CandidateFc;
import com.supermart.delivery.fulfillment.FcSelector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Builds the delivery promise for one item, seller and customer zip:
 * eligibility -> stocked FCs nearest first -> carrier lanes to the zip3 -> dates -> best option per service level.
 */
@Service
public class DeliveryPromiseService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryPromiseService.class);
    private static final DateTimeFormatter ARRIVES = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US);

    /** Earliest delivery wins, then cheapest, then nearest FC. */
    private static final Comparator<DeliveryOption> BEST = Comparator
            .comparing(DeliveryOption::deliverBy)
            .thenComparing(DeliveryOption::shippingCost)
            .thenComparingDouble(DeliveryOption::fcDistanceMiles);

    private final ReferenceDataCache cache;
    private final EligibilityClient eligibility;
    private final FcSelector fcSelector;
    private final DeliveryDateCalculator calculator;
    private final PromiseProperties props;
    private final Clock clock;

    public DeliveryPromiseService(ReferenceDataCache cache, EligibilityClient eligibility, FcSelector fcSelector,
                                  DeliveryDateCalculator calculator, PromiseProperties props, Clock clock) {
        this.cache = cache;
        this.eligibility = eligibility;
        this.fcSelector = fcSelector;
        this.calculator = calculator;
        this.props = props;
        this.clock = clock;
    }

    /**
     * @param asOf evaluate as if it were this moment (demo/testing); null means now
     * @throws UnknownZipException if the zip is not in reference data
     */
    public DeliveryPromise promise(String itemId, String sellerId, String zip, int qty, Instant asOf) {
        Instant now = asOf != null ? asOf : clock.instant();
        ZipInfo dest = cache.zip(zip).orElseThrow(() -> new UnknownZipException(zip));

        Optional<Seller> seller = cache.seller(sellerId);
        if (seller.isEmpty()) {
            return DeliveryPromise.ineligible(itemId, sellerId, zip, qty, now, List.of("UNKNOWN_SELLER"));
        }

        EligibilityResult elig;
        try {
            elig = eligibility.check(itemId, sellerId, dest);
        } catch (RuntimeException e) {
            // No promise beats a wrong promise: if we cannot confirm eligibility, show no date.
            log.warn("Eligibility check failed for item {}: {}", itemId, e.toString());
            return DeliveryPromise.ineligible(itemId, sellerId, zip, qty, now, List.of("ELIGIBILITY_UNAVAILABLE"));
        }
        if (!elig.eligible()) {
            return DeliveryPromise.ineligible(itemId, sellerId, zip, qty, now, elig.notes());
        }

        List<CandidateFc> stocked = fcSelector.stockedCandidates(seller.get(), itemId, qty, dest);
        List<DeliveryOption> options = new ArrayList<>();
        List<UnavailableOption> unavailable = new ArrayList<>();

        for (ServiceLevel level : ServiceLevel.values()) {
            if (!elig.allowedServiceLevels().contains(level)) {
                unavailable.add(new UnavailableOption(level, "NOT_ELIGIBLE_FOR_ITEM"));
                continue;
            }
            Result result = bestOption(level, stocked, dest, now);
            if (result.option() != null) {
                options.add(result.option());
            } else {
                unavailable.add(new UnavailableOption(level, result.reason()));
            }
        }
        return new DeliveryPromise(itemId, sellerId, zip, qty, true, elig.notes(), now, options, unavailable);
    }

    private record Result(DeliveryOption option, String reason) {
    }

    private Result bestOption(ServiceLevel level, List<CandidateFc> stocked, ZipInfo dest, Instant now) {
        List<CandidateFc> candidates = level == ServiceLevel.SAME_DAY
                ? stocked.stream().filter(c -> c.distanceMiles() <= props.sameDayRadiusMiles()).toList()
                : stocked;
        if (candidates.isEmpty()) {
            return new Result(null, level == ServiceLevel.SAME_DAY ? "NO_INVENTORY_WITHIN_SAME_DAY_RADIUS" : "NO_INVENTORY");
        }

        boolean anyLane = false;
        DeliveryOption best = null;
        for (CandidateFc candidate : candidates) {
            for (CarrierLane lane : cache.lanes(candidate.fc().fcId(), dest.zip3(), level)) {
                anyLane = true;
                Optional<Carrier> carrier = cache.carrier(lane.carrierId());
                if (carrier.isEmpty()) {
                    continue;
                }
                Optional<Quote> quote = calculator.quote(candidate.fc(), carrier.get(), lane, now);
                if (quote.isEmpty()) {
                    continue;
                }
                DeliveryOption option = toOption(level, quote.get(), candidate, carrier.get(), lane, now);
                if (best == null || BEST.compare(option, best) < 0) {
                    best = option;
                }
            }
        }
        if (best != null) {
            return new Result(best, null);
        }
        if (!anyLane) {
            return new Result(null, "NO_CARRIER_COVERAGE");
        }
        return new Result(null, level == ServiceLevel.SAME_DAY ? "PAST_SAME_DAY_CUTOFF" : "NO_DELIVERY_DATE");
    }

    private static DeliveryOption toOption(ServiceLevel level, Quote quote, CandidateFc candidate, Carrier carrier,
                                           CarrierLane lane, Instant now) {
        long minutesLeft = Math.max(0, Duration.between(now, quote.orderBy().toInstant()).toMinutes());
        LocalDate today = now.atZone(quote.orderBy().getZone()).toLocalDate();
        return new DeliveryOption(
                level,
                quote.deliverBy(),
                quote.shipDate(),
                quote.orderBy().toOffsetDateTime(),
                minutesLeft,
                message(today, quote.deliverBy(), minutesLeft),
                candidate.fc().fcId(),
                candidate.distanceMiles(),
                carrier.carrierId(),
                carrier.name(),
                lane.transitDays(),
                lane.cost());
    }

    static String message(LocalDate today, LocalDate deliverBy, long minutesLeft) {
        long days = ChronoUnit.DAYS.between(today, deliverBy);
        String when = days == 0 ? "Get it today"
                : days == 1 ? "Get it tomorrow"
                : "Arrives " + deliverBy.format(ARRIVES);
        if (minutesLeft >= 24 * 60) {
            return when;
        }
        return when + " - order within " + formatMinutes(minutesLeft);
    }

    private static String formatMinutes(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        if (h == 0) {
            return m + " mins";
        }
        String hours = h + (h == 1 ? " hr" : " hrs");
        return m == 0 ? hours : hours + " " + m + " mins";
    }
}
