package com.supermart.delivery.domain;

import java.util.List;
import java.util.Set;

/**
 * Answer from the eligibility system.
 *
 * @param allowedServiceLevels the delivery speeds this item may use
 * @param notes                why the item is restricted or ineligible, e.g. OVERSIZED
 */
public record EligibilityResult(boolean eligible, Set<ServiceLevel> allowedServiceLevels, List<String> notes) {

    public static EligibilityResult ineligible(List<String> notes) {
        return new EligibilityResult(false, Set.of(), notes);
    }
}
