package com.fix.fixnow.controller;

import com.fix.fixnow.model.*;
import com.fix.fixnow.model.ModerationEvent.Action;
import com.fix.fixnow.repository.*;
import com.fix.fixnow.security.SessionAuthConstants;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Controller
public class ModerationController {
    private final UserRepo users;
    private final ServiceRequestRepo requests;
    private final ModerationRepo events;
    private final MessageRepo messages;

    public ModerationController(UserRepo users, ServiceRequestRepo requests, ModerationRepo events, MessageRepo messages) {
        this.users = users;
        this.requests = requests;
        this.events = events;
        this.messages = messages;
    }

    @GetMapping("/admin/live-chat")
    public String live(Model model) {
        var jobs = requests.findByStatus(ServiceRequest.ACCEPTED).stream()
                .filter(job -> job.getTechnician() != null && job.getTechnician().getUser() != null)
                .sorted(java.util.Comparator.comparing(ServiceRequest::getId).reversed()).toList();
        model.addAttribute("jobs", jobs);
        model.addAttribute("threads", messages.findByRequest_StatusOrderByTimestampDescIdDesc(ServiceRequest.ACCEPTED)
                .stream().collect(Collectors.groupingBy(m -> m.getRequest().getId())));
        return "layout/moderation :: live";
    }

    @Transactional
    @PostMapping("/admin/manage/moderation")
    public String moderate(@RequestParam String action, @RequestParam(required = false) Long requestId,
                           @RequestParam(required = false) Long accountId, @RequestParam(defaultValue = "") String reason,
                           HttpSession session, RedirectAttributes flash) {
        reason = reason.strip();
        if (reason.isBlank() || reason.length() > 500) return error(flash, "Enter a reason of 1–500 characters.");
        Action operation;
        try { operation = Action.valueOf(action); }
        catch (IllegalArgumentException ex) { return error(flash, "Unknown action."); }

        ServiceRequest job = requestId == null ? null : requests.findLockedById(requestId).orElse(null);
        if (requestId != null && (job == null || !ServiceRequest.ACCEPTED.equals(job.getStatus())))
            return error(flash, "This conversation is no longer active.");
        User target = null;
        String result;
        switch (operation) {
            case BLOCK_CHAT, UNBLOCK_CHAT -> {
                boolean block = operation == Action.BLOCK_CHAT;
                if (job == null || job.isChatBlocked() == block) return error(flash, "Chat status has already changed.");
                job.setChatBlocked(block);
                result = "Chat for request #" + requestId + (block ? " blocked." : " unblocked.");
            }
            case SUSPEND, RESTORE, WARN -> {
                target = accountId == null ? null : users.findLockedById(accountId).orElse(null);
                if (target == null || target.getRole() == Role.ADMIN) return error(flash, "Choose a customer or technician.");
                if (job != null && !job.getUser().getId().equals(accountId)
                        && (job.getTechnician() == null || !job.getTechnician().getUser().getId().equals(accountId)))
                    return error(flash, "This account is not in the conversation.");
                if (operation == Action.WARN) {
                    result = "Private warning sent to " + target.getName() + ".";
                } else {
                    boolean suspend = operation == Action.SUSPEND;
                    if (target.isSuspended() == suspend) return error(flash, "Account status has already changed.");
                    target.setSuspended(suspend);
                    result = target.getName() + (suspend ? " suspended. Existing sessions revoked." : " restored. Sign-in is available again.");
                }
            }
            default -> { return error(flash, "Unknown action."); }
        }
        events.save(new ModerationEvent((Long) session.getAttribute(SessionAuthConstants.AUTH_USER_ID),
                operation, target, job, null, reason));
        flash.addFlashAttribute("successMessage", result);
        return "redirect:/admin/dashboard";
    }

    private String error(RedirectAttributes flash, String text) {
        flash.addFlashAttribute("errorMessage", text);
        return "redirect:/admin/dashboard";
    }

    public record Notice(Long id, Long requestId, String date, String text) {}

    @GetMapping("/api/moderation/notices")
    public ResponseEntity<List<Notice>> notices(HttpSession session) {
        Long id = (Long) session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        var format = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", java.util.Locale.ENGLISH);
        var notices = events.findByAccountIdAndActionOrderByIdDesc(id, Action.WARN).stream()
                .map(e -> new Notice(e.getId(), e.getRequestId(), format.format(e.getCreatedAt()), e.getReason())).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(notices);
    }
}
