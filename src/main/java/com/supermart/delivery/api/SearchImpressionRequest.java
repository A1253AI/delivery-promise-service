package com.supermart.delivery.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** @param asOf optional: evaluate as if it were this moment (demo only) */
public record SearchImpressionRequest(
        @NotBlank String source,
        String query,
        String sessionId,
        @NotBlank @Pattern(regexp = "\\d{5}") String zip,
        @NotEmpty @Size(max = 50) List<@Valid Item> items,
        Instant asOf) {

    public record Item(@NotBlank String itemId, @NotBlank String sellerId, @Min(1) @Max(99) Integer qty) {
    }
}
