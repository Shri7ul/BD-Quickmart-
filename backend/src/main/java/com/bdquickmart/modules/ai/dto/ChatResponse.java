package com.bdquickmart.modules.ai.dto;

import java.util.List;

/**
 * Chatbot reply. {@code products} only contains products returned by tool
 * calls (or the local search fallback) with live price and stock.
 * {@code suggestedActions} is a list of stable tokens the app may render as
 * chips: {@code view_products}, {@code add_to_cart}, {@code view_orders},
 * {@code retry}.
 */
public record ChatResponse(
        String reply,
        List<ChatProduct> products,
        List<String> suggestedActions) {
}
