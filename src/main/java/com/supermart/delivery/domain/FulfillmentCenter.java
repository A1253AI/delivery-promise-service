package com.supermart.delivery.domain;

import java.time.LocalTime;

/**
 * @param sameDayCutoff  local time by which an order must be placed to be delivered today
 * @param standardCutoff local time by which an order must be placed to ship today
 * @param processingDays working days between release to the FC and hand-off to the carrier
 */
public record FulfillmentCenter(
        String fcId,
        String name,
        String zip,
        double lat,
        double lon,
        String timezone,
        LocalTime sameDayCutoff,
        LocalTime standardCutoff,
        int processingDays,
        boolean active) {
}
