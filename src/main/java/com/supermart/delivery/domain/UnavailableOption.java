package com.supermart.delivery.domain;

/** A service level we could not promise, and why. Useful for debugging and analytics. */
public record UnavailableOption(ServiceLevel serviceLevel, String reason) {
}
