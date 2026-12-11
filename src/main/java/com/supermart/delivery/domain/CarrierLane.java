package com.supermart.delivery.domain;

import java.math.BigDecimal;

/** A carrier service from one FC to a destination zip3, with its transit time in carrier working days. */
public record CarrierLane(
        String carrierId,
        String fcId,
        String destZip3,
        ServiceLevel serviceLevel,
        int transitDays,
        BigDecimal cost) {
}
