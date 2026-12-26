package com.fix.fixnow.controller;

import com.fix.fixnow.dto.MessageDTO;
import com.fix.fixnow.dto.MessageResponseDTO;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.ChatService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping(value = "/send", consumes = "application/json")
    public MessageResponseDTO send(@Valid @RequestBody MessageDTO dto, HttpSession session) {
        return chatService.sendMessage(
                currentUserId(session),
                dto.getReceiverId(),
                dto.getRequestId(),
                dto.getContent(), List.of()
        );
    }

    @PostMapping(value = "/send", consumes = "multipart/form-data")
    public MessageResponseDTO sendPhotos(@RequestParam Long receiverId, @RequestParam Long requestId,
                                         @RequestParam(defaultValue = "") String content,
                                         @RequestParam(required = false) List<org.springframework.web.multipart.MultipartFile> photos,
                                         HttpSession session) {
        return chatService.sendMessage(currentUserId(session), receiverId, requestId, content, photos);
    }

    @GetMapping("/notifications")
    public List<com.fix.fixnow.repository.MessageRepo.Notice> notifications(HttpSession session) {
        return chatService.notifications(currentUserId(session));
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@RequestParam Long job, @RequestParam Long through, HttpSession session) {
        chatService.markRead(currentUserId(session), job, through);
    }

    @GetMapping("/{requestId}")
    public org.springframework.http.ResponseEntity<List<MessageResponseDTO>> getChat(@PathVariable Long requestId, HttpSession session) {
        var conversation = chatService.getMessages(requestId, currentUserId(session));
        return org.springframework.http.ResponseEntity.ok()
                .header("X-Chat-Open", Boolean.toString(conversation.open()))
                .header("X-Chat-Paused", Boolean.toString(conversation.paused()))
                .header("Cache-Control", "no-store")
                .body(conversation.messages());
    }

    private Long currentUserId(HttpSession session) {
        Object userId = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        if (userId instanceof Long id) {
            return id;
        }
        if (userId instanceof Number number) {
            return number.longValue();
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
    }
}
