package com.supermart.delivery.domain;

/** Delivery speeds we can promise. Enum order is the order options are returned in. */
public enum ServiceLevel {
    /** Delivered today by a local courier, if ordered before the FC's same-day cutoff. */
    SAME_DAY,
    /** Parcel shipping, typically 2-3 business days. */
    STANDARD
}
