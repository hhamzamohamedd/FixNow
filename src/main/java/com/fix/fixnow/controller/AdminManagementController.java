package com.fix.fixnow.controller;

import com.fix.fixnow.model.*;
import com.fix.fixnow.repository.*;
import com.fix.fixnow.service.PricingService;
import com.fix.fixnow.service.TechnicianService;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/manage")
public class AdminManagementController {
    private final ServiceRequestRepo requests;
    private final MessageRepo messages;
    private final ReviewRepo reviews;
    private final UserRepo users;
    private final TechnicianRepo technicians;
    private final TechnicianService jobs;
    private final PricingService pricing;
    private final ModerationRepo moderation;

    public AdminManagementController(ServiceRequestRepo requests, MessageRepo messages, ReviewRepo reviews,
                                     UserRepo users, TechnicianRepo technicians, TechnicianService jobs,
                                     PricingService pricing, ModerationRepo moderation) {
        this.requests = requests;
        this.messages = messages;
        this.reviews = reviews;
        this.users = users;
        this.technicians = technicians;
        this.jobs = jobs;
        this.pricing = pricing;
        this.moderation = moderation;
    }

    @Transactional
    @PostMapping("/{kind}/{id}")
    public String manage(@PathVariable String kind, @PathVariable Long id,
                         @RequestParam Map<String, String> fields, RedirectAttributes flash,
                         @SessionAttribute(com.fix.fixnow.security.SessionAuthConstants.AUTH_USER_ID) Long adminId) {
        boolean delete = "delete".equals(fields.get("action"));
        if (delete && !"yes".equals(fields.get("confirm"))) return error(flash, "Confirm deletion first.");
        if (!delete && !"edit".equals(fields.get("action"))) return error(flash, "Choose an action.");
        String problem = switch (kind) {
            case "request" -> request(id, delete, fields);
            case "review" -> review(id, delete, fields);
            case "message" -> message(id, delete, fields, adminId);
            case "account" -> account(id, delete, fields);
            default -> "Unknown record type.";
        };
        if (problem != null) return error(flash, problem);
        flash.addFlashAttribute("successMessage", (delete ? "Deleted " : "Updated ") + kind + " #" + id + ".");
        return "redirect:/admin/dashboard";
    }

    private String request(Long id, boolean delete, Map<String, String> fields) {
        ServiceRequest job = requests.findLockedById(id).orElse(null);
        if (job == null) return "Request no longer exists.";
        if (delete) {
            Technician tech = job.getTechnician();
            boolean active = ServiceRequest.ACCEPTED.equals(job.getStatus()) || ServiceRequest.ASSIGNED.equals(job.getStatus());
            messages.deleteAll(messages.findByRequestId(id));
            List<Review> linked = reviews.findByRequest_Id(id);
            reviews.deleteAll(linked);
            linked.forEach(review -> refreshRating(review.getTechnician()));
            job.getUser().cancelCardSave(job.getPaymobOrderId());
            requests.delete(job);
            requests.flush();
            if (active && tech != null && !jobs.hasActiveAssignedJobs(tech.getId())) tech.setAvailable(true);
            return null;
        }
        String description = fields.getOrDefault("description", "").strip();
        String location = fields.getOrDefault("location", "").strip();
        if (invalid(description, 255) || invalid(location, 255)) return "Enter a description and location up to 255 characters each.";
        String category = fields.getOrDefault("category", job.getCategory());
        String urgency = fields.getOrDefault("urgency", job.getUrgency());
        if (!category.equals(job.getCategory()) || !urgency.equals(job.getUrgency())) {
            if (!job.isQuoteEditable()) return "The quote is locked because checkout has started.";
            if (java.util.Arrays.stream(com.fix.fixnow.model.ServiceCategory.values()).noneMatch(c -> c.name().equals(category))
                    || !List.of("NORMAL","URGENT","EMERGENCY").contains(urgency)) return "Invalid service or urgency.";
            job.setCategory(category);
            job.setUrgency(urgency);
            job.setPriceEgp(pricing.quote(category, urgency));
        }
        job.setDescription(description);
        job.setLocation(location);
        return null;
    }

    private String review(Long id, boolean delete, Map<String, String> fields) {
        Review review = reviews.findById(id).orElse(null);
        if (review == null) return "Review no longer exists.";
        if (delete) reviews.delete(review);
        else {
            String comment = fields.getOrDefault("comment", "").strip();
            String rating = fields.getOrDefault("rating", "");
            if (invalid(comment, 255) || !rating.matches("[1-5]")) return "Enter a review and a rating from 1 to 5.";
            review.setRating(Integer.parseInt(rating));
            review.setComment(comment);
        }
        refreshRating(review.getTechnician());
        return null;
    }

    private void refreshRating(Technician technician) {
        reviews.flush();
        technician.setRating(reviews.findByTechnician_Id(technician.getId()).stream()
                .mapToInt(Review::getRating).average().orElse(0));
    }

    private String message(Long id, boolean delete, Map<String, String> fields, Long adminId) {
        Message message = messages.findById(id).orElse(null);
        if (message == null) return "Message no longer exists.";
        String reason = fields.getOrDefault("reason", "").strip();
        if (reason.length() > 500) return "Use up to 500 characters for the reason.";
        if (delete) messages.delete(message);
        else {
            String content = fields.getOrDefault("content", "").strip();
            if (invalid(content, 500)) return "Enter a message up to 500 characters.";
            message.setContent(content);
        }
        moderation.save(new ModerationEvent(adminId, delete ? ModerationEvent.Action.DELETE_MESSAGE
                : ModerationEvent.Action.EDIT_MESSAGE, message.getSender(), message.getRequest(), id,
                reason.isBlank() ? "Message moderation" : reason));
        return null;
    }

    private String account(Long id, boolean delete, Map<String, String> fields) {
        User user = users.findById(id).orElse(null);
        if (user == null || user.getRole() == Role.ADMIN) return "Choose a customer or technician.";
        Technician tech = technicians.findByUser_Id(id).orElse(null);
        if (delete) {
            if (!user.getRequests().isEmpty() || !user.getReviews().isEmpty()
                    || (tech != null && (!tech.getRequests().isEmpty() || !tech.getReviews().isEmpty()))
                    || messages.existsBySender_IdOrReceiver_Id(id, id))
                return "Delete the linked requests, reviews and messages before deleting this account.";
            if (tech != null) technicians.delete(tech);
            users.delete(user);
            return null;
        }
        String name = fields.getOrDefault("name", "").strip();
        String phone = fields.getOrDefault("phone", "").strip();
        if (invalid(name, 100) || (!phone.isEmpty() && !phone.matches("^\\+20[0-9]{10}$")))
            return "Check the name and phone number.";
        if (tech != null) {
            String skill = fields.getOrDefault("skill", "").strip();
            if (invalid(skill, 100)) return "Enter a technician skill.";
            if (!skill.equals(tech.getSkill()) && jobs.hasActiveAssignedJobs(tech.getId()))
                return "Complete active jobs before changing the technician's skill.";
            tech.setName(name);
            tech.setSkill(skill);
        }
        user.setName(name);
        user.setPhone(phone.isEmpty() ? null : phone);
        return null;
    }

    private boolean invalid(String value, int max) {
        return value.isBlank() || value.length() > max;
    }

    private String error(RedirectAttributes flash, String message) {
        flash.addFlashAttribute("errorMessage", message);
        return "redirect:/admin/dashboard";
    }
}
