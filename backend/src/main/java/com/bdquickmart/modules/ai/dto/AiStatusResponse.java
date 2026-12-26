package com.bdquickmart.modules.ai.dto;

/** Public AI availability probe: {@code {enabled, provider}} only — no key, no model. */
public record AiStatusResponse(boolean enabled, String provider) {
}
