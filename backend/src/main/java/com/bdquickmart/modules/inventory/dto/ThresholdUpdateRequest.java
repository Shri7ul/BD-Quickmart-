package com.bdquickmart.modules.inventory.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Threshold-only update. Stock is never changed by this operation. */
public record ThresholdUpdateRequest(
        @Min(value = 0, message = "reorderThreshold must be >= 0")
        @Max(value = 100000, message = "reorderThreshold must be <= 100000")
        int reorderThreshold) {
}
