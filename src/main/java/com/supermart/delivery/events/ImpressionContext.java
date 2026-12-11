package com.supermart.delivery.events;

/**
 * Where a promise was shown.
 *
 * @param source       e.g. GOOGLE_SEARCH, SUPERMART_PDP, DIRECT
 * @param impressionId groups all items shown on one search results page
 */
public record ImpressionContext(String source, String impressionId, String query, String sessionId) {
}
