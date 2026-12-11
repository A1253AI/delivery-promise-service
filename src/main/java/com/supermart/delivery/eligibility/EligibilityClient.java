package com.supermart.delivery.eligibility;

import com.supermart.delivery.domain.EligibilityResult;
import com.supermart.delivery.domain.ZipInfo;

/** Port to the eligibility system: may this item ship to this destination, and at which speeds? */
public interface EligibilityClient {

    EligibilityResult check(String itemId, String sellerId, ZipInfo destination);
}
