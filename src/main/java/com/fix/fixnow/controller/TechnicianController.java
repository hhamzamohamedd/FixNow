package com.fix.fixnow.controller;

import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.TechnicianService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

@Controller
@RequestMapping("/technician")
public class TechnicianController {

    private final TechnicianService technicianService;
    private final TechnicianRepo technicianRepo;

    public TechnicianController(TechnicianService technicianService, TechnicianRepo technicianRepo) {
        this.technicianService = technicianService;
        this.technicianRepo = technicianRepo;
    }

    @GetMapping("/queue")
    public String queue(HttpSession session, Model model) {
        Long id = currentTechnicianId(session);
        if (id == null) return "redirect:/login";
        model.addAttribute("availableRequests", technicianService.getAvailableRequestsForTechnician(id));
        model.addAttribute("columns", List.of(true));
        model.addAttribute("history", false);
        model.addAttribute("serverTime", System.currentTimeMillis());
        return "technicianDashboard :: jobBoard";
    }

    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model, @RequestParam(defaultValue = "false") boolean history) {
        model.addAttribute("history", history);
        model.addAttribute("columns", history ? List.of(false) : List.of(true, false));
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }

        Optional<Technician> technician = currentTechnician(session);
        if (technician.isPresent()) {
            Long technicianId = technician.get().getId();
            List<ServiceRequest> availableRequests;
            try {
                availableRequests = technicianService.getAvailableRequestsForTechnician(technicianId);
            } catch (RuntimeException ex) {
                availableRequests = List.of();
                model.addAttribute("errorMessage", "Could not load available requests.");
            }
            List<ServiceRequest> assignedRequests;
            try {
                assignedRequests = technicianService.getAssignedRequests(technicianId);
            } catch (RuntimeException ex) {
                assignedRequests = List.of();
                model.addAttribute("errorMessage", "Could not load assigned requests.");
            }
            boolean hasActiveAssignedJobs = technicianService.hasActiveAssignedJobs(technicianId);
            model.addAttribute("availableRequests", availableRequests);
            model.addAttribute("availableRequestsCount", availableRequests.size());
            model.addAttribute("assignedRequests", assignedRequests);
            model.addAttribute("visibleJobs", assignedRequests.stream()
                    .filter(job -> ServiceRequest.COMPLETED.equals(job.getStatus()) == history)
                    .sorted(java.util.Comparator.comparing(ServiceRequest::getId).reversed()).toList());
            model.addAttribute("assignedJobsCount", assignedRequests.stream().filter(request -> !ServiceRequest.COMPLETED.equals(request.getStatus())).count());
            model.addAttribute("completedJobsCount", assignedRequests.stream().filter(request -> ServiceRequest.COMPLETED.equals(request.getStatus())).count());
            model.addAttribute("totalEarningsEgp", technicianService.getTotalEarnings(technicianId));
            model.addAttribute("availabilityStatus", technician.get().isAvailable() ? "Available" : "Busy");
            model.addAttribute("technicianAvailable", technician.get().isAvailable());
            model.addAttribute("hasActiveAssignedJobs", hasActiveAssignedJobs);
            model.addAttribute("technicianSkill", technician.get().getSkill());
            model.addAttribute("technicianDescription", technician.get().getDescription());
            if (technician.get().getReviews() != null) {
                model.addAttribute("reviewCount", technician.get().getReviews().size());
            }
        } else {
            model.addAttribute("availableRequests", List.of());
            model.addAttribute("availableRequestsCount", 0);
            model.addAttribute("assignedRequests", List.of());
            model.addAttribute("visibleJobs", List.of());
            model.addAttribute("assignedJobsCount", 0);
            model.addAttribute("completedJobsCount", 0);
            model.addAttribute("totalEarningsEgp", java.math.BigDecimal.ZERO);
            model.addAttribute("reviewCount", 0);
            model.addAttribute("availabilityStatus", "Profile not found");
            model.addAttribute("technicianAvailable", false);
            model.addAttribute("hasActiveAssignedJobs", false);
        }

        Object technicianName = session.getAttribute(SessionAuthConstants.AUTH_NAME);
        if (technicianName != null) {
            model.addAttribute("technicianName", technicianName);
        }

        model.addAttribute("serverTime", System.currentTimeMillis());
        return "technicianDashboard";
    }

    @PostMapping("/warnings/{id}/acknowledge")
    public String acknowledgeWarning(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        Long technicianId = currentTechnicianId(session);
        if (technicianId == null || !technicianService.acknowledgeWarning(id, technicianId))
            return "redirect:/access-denied";
        flash.addFlashAttribute("successMessage", "Warning acknowledged for job #" + id + ".");
        return "redirect:/technician/dashboard";
    }

    @PostMapping("/availability")
    public String updateAvailability(@RequestParam boolean available, HttpSession session, RedirectAttributes redirectAttributes) {
        Long technicianId = currentTechnicianId(session);
        if (technicianId == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Technician profile not found.");
            return "redirect:/technician/dashboard?error=profile_not_found";
        }

        try {
            technicianService.updateAvailability(technicianId, available);
            redirectAttributes.addFlashAttribute("successMessage", available ? "You are available for matching now." : "You are unavailable for new jobs now.");
            return "redirect:/technician/dashboard?success=availability_updated";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/technician/dashboard?error=availability_failed";
        }
    }

    @PostMapping("/request/{id}/accept")
    public String acceptRequest(@PathVariable("id") Long requestId, HttpSession session, RedirectAttributes redirectAttributes) {
        Long technicianId = currentTechnicianId(session);
        if (technicianId == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Technician profile not found.");
            return "redirect:/technician/dashboard?error=profile_not_found";
        }

        try {
            technicianService.acceptRequest(requestId, technicianId);
            redirectAttributes.addFlashAttribute("successMessage", "Request accepted successfully.");
            return "redirect:/technician/dashboard?success=request_accepted";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "This request is no longer available to you. Check your active jobs or choose another request.");
            return "redirect:/technician/dashboard?error=accept_failed";
        }
    }

    @PostMapping("/request/{id}/complete")
    public String completeRequest(@PathVariable("id") Long requestId, HttpSession session, RedirectAttributes redirectAttributes) {
        Long technicianId = currentTechnicianId(session);
        if (technicianId == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Technician profile not found.");
            return "redirect:/technician/dashboard?error=profile_not_found";
        }

        try {
            technicianService.completeRequest(requestId, technicianId);
            redirectAttributes.addFlashAttribute("successMessage", "Request completed successfully.");
            return "redirect:/technician/dashboard?success=request_completed";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not complete request.");
            return "redirect:/technician/dashboard?error=complete_failed";
        }
    }

    private Long currentTechnicianId(HttpSession session) {
        Long userId = currentUserId(session);
        return userId == null ? null : technicianRepo.findIdByUserId(userId).orElse(null);
    }

    private Optional<Technician> currentTechnician(HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return Optional.empty();
        }
        return technicianRepo.findByUser_Id(userId);
    }

    private Long currentUserId(HttpSession session) {
        Object userId = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        if (userId instanceof Long id) {
            return id;
        }
        if (userId instanceof Number number) {
            return number.longValue();
        }
        return null;
    }
}
