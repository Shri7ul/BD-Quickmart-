package com.bdquickmart.modules.ai.dto;

import java.util.List;

/**
 * Request body for {@code POST /api/v1/customer/chat}. {@code message} is
 * required (max 500 chars by default); {@code history} is optional and only
 * the last 10 entries are forwarded to the model.
 */
public record ChatRequest(String message, List<ChatMessage> history) {
}
