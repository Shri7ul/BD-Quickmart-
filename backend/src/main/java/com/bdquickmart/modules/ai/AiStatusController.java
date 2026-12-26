package com.bdquickmart.modules.ai;

import com.bdquickmart.common.api.ApiResponse;
import com.bdquickmart.common.api.ApiResponses;
import com.bdquickmart.modules.ai.dto.AiStatusResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public availability probe used by the customer app to decide whether to
 * show the chat entry point. Exposes only {@code {enabled, provider}}.
 */
@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "AI status", description = "Public chatbot availability probe")
public class AiStatusController {

    private final AiChatService aiChatService;

    public AiStatusController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    @GetMapping("/status")
    public ApiResponse<AiStatusResponse> status(HttpServletRequest request) {
        return ApiResponses.success(aiChatService.status(), request);
    }
}
