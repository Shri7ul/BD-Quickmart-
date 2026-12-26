package com.bdquickmart.modules.ai;

import com.bdquickmart.common.api.ApiResponse;
import com.bdquickmart.common.api.ApiResponses;
import com.bdquickmart.modules.ai.dto.ChatRequest;
import com.bdquickmart.modules.ai.dto.ChatResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated customer chatbot endpoint. The customer identity is always
 * taken from the JWT principal; the request body can never choose a user.
 */
@RestController
@RequestMapping("/api/v1/customer")
@Tag(name = "Customer chat", description = "Groq-powered shopping assistant")
public class CustomerChatController {

    private final AiChatService aiChatService;

    public CustomerChatController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    @PostMapping("/chat")
    public ApiResponse<ChatResponse> chat(@RequestBody(required = false) ChatRequest body,
                                          HttpServletRequest request) {
        String customerPublicId = request.getUserPrincipal() == null
                ? "" : request.getUserPrincipal().getName();
        return ApiResponses.success(aiChatService.chat(customerPublicId, body), request);
    }
}
