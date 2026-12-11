package com.supermart.delivery.eligibility;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supermart.delivery.cache.SeedData;
import com.supermart.delivery.domain.EligibilityResult;
import com.supermart.delivery.domain.ServiceLevel;
import com.supermart.delivery.domain.ZipInfo;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Stands in for the real eligibility system, using rules from data/eligibility.json. */
@Component
public class MockEligibilityClient implements EligibilityClient {

    record ItemRule(String itemId,
                    String title,
                    boolean eligible,
                    Set<ServiceLevel> allowedServiceLevels,
                    Set<String> restrictedStates,
                    List<String> notes) {
    }

    private final Map<String, ItemRule> rules;

    public MockEligibilityClient(ObjectMapper mapper) {
        List<ItemRule> list = SeedData.read(mapper, "data/eligibility.json", new TypeReference<>() {});
        this.rules = list.stream().collect(Collectors.toUnmodifiableMap(ItemRule::itemId, Function.identity()));
    }

    @Override
    public EligibilityResult check(String itemId, String sellerId, ZipInfo destination) {
        ItemRule rule = rules.get(itemId);
        if (rule == null) {
            return EligibilityResult.ineligible(List.of("ITEM_NOT_FOUND"));
        }
        if (!rule.eligible()) {
            return EligibilityResult.ineligible(rule.notes());
        }
        if (rule.restrictedStates().contains(destination.state())) {
            return EligibilityResult.ineligible(List.of("RESTRICTED_IN_STATE:" + destination.state()));
        }
        return new EligibilityResult(true, rule.allowedServiceLevels(), rule.notes());
    }
}
