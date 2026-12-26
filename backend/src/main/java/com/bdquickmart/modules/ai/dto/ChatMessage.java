package com.bdquickmart.modules.ai.dto;

/** One prior chat message supplied by the client (only user/assistant roles are accepted). */
public record ChatMessage(String role, String content) {
}
