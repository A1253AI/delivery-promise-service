package com.supermart.delivery.promise;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param sameDayRadiusMiles same-day is only offered from FCs within this distance of the customer */
@ConfigurationProperties("delivery.promise")
public record PromiseProperties(@DefaultValue("50") double sameDayRadiusMiles) {
}
