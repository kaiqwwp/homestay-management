package com.homestay.homestay.controller.api;

import com.homestay.homestay.dto.ai.ChatMessageDto;
import com.homestay.homestay.service.AiChatService;
import com.homestay.homestay.service.EmailService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiChatApiController {

    private final AiChatService aiChatService;
    private final EmailService emailService;

    public AiChatApiController(AiChatService aiChatService, EmailService emailService) {
        this.aiChatService = aiChatService;
        this.emailService = emailService;
    }

    @PostMapping("/chat")
    public ResponseEntity<Map<String, String>> chat(@RequestBody ChatMessageDto request) {
        String reply = aiChatService.reply(request.getMessage(), request.getHistory());
        return ResponseEntity.ok(Map.of("reply", reply));
    }

    @GetMapping("/mail-status")
    public ResponseEntity<Map<String, Object>> mailStatus() {
        return ResponseEntity.ok(emailService.getMailDiagnostics());
    }
}
