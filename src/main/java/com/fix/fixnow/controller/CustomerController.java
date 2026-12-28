package com.fix.fixnow.controller;

import com.fix.fixnow.dto.ReviewDTO;
import com.fix.fixnow.dto.ServiceRequestDTO;
import com.fix.fixnow.model.Review;
import com.fix.fixnow.model.ServiceCategory;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.ReviewRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.service.TechnicianPresence;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.CustomerService;
import com.fix.fixnow.service.RequestTimelineService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Optional;

@Controller
public class CustomerController {

    private final CustomerService customerService;
    private final ServiceRequestRepo serviceRequestRepo;
    private final UserRepo userRepo;
    private final TechnicianPresence presence;
    private final ReviewRepo reviewRepo;
    private final RequestTimelineService requestTimelineService;
    private final com.fix.fixnow.service.PricingService pricingService;
    private final com.fix.fixnow.repository.ServiceRepo serviceRepo;

    public CustomerController(CustomerService customerService, ServiceRequestRepo serviceRequestRepo, UserRepo userRepo, TechnicianPresence presence, ReviewRepo reviewRepo, RequestTimelineService requestTimelineService, com.fix.fixnow.service.PricingService pricingService, com.fix.fixnow.repository.ServiceRepo serviceRepo) {
        this.customerService = customerService;
        this.serviceRequestRepo = serviceRequestRepo;
        this.userRepo = userRepo;
        this.presence = presence;
        this.reviewRepo = reviewRepo;
        this.requestTimelineService = requestTimelineService;
        this.pricingService = pricingService;
        this.serviceRepo = serviceRepo;
    }

    @GetMapping("/api/customer/accepted-requests")
    @ResponseBody
    public List<Long> acceptedRequests(HttpSession session) {
        return serviceRequestRepo.acceptedRequestIds(currentUserId(session));
    }

    @GetMapping("/api/customer/request-statuses")
    @ResponseBody
    public java.util.Map<Long, String> requestStatuses(HttpSession session) {
        Long userId = currentUserId(session);
        if (userId == null) return java.util.Map.of();
        return customerService.getMyRequests(userId).stream()
                .filter(request -> request.getId() != null)
                .collect(java.util.stream.Collectors.toMap(ServiceRequest::getId, ServiceRequest::getStatus));
    }

    @GetMapping("/api/customer/available-technicians")
    @ResponseBody
    public long availableTechnicians(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("X-Presence-Revision", Long.toString(presence.revision()));
        return presence.countAvailable();
    }

    @GetMapping("/customer/dashboard")
    public String dashboard(HttpSession session, Model model, @RequestParam(defaultValue = "false") boolean history) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }

        List<ServiceRequest> requests = customerService.getMyRequests(userId);
        List<Long> reviewableRequestIds = requests.stream()
                .filter(this::isReviewable)
                .map(ServiceRequest::getId)
                .toList();
        var groups = requests.stream().sorted(java.util.Comparator.comparing(ServiceRequest::getId).reversed())
                .collect(java.util.stream.Collectors.partitioningBy(job -> ServiceRequest.COMPLETED.equals(job.getStatus())
                        || ServiceRequest.CANCELLED.equals(job.getStatus())));
        model.addAttribute("history", history);
        model.addAttribute("requests", groups.get(history));
        model.addAttribute("activeRequestsCount", groups.get(false).size());
        model.addAttribute("completedRequestsCount", groups.get(true).stream()
                .filter(job -> ServiceRequest.COMPLETED.equals(job.getStatus())).count());
        model.addAttribute("historyRequestsCount", groups.get(true).size());
        model.addAttribute("balanceDue", groups.get(true).stream().anyMatch(ServiceRequest::isPayable));
        model.addAttribute("pendingReviewsCount", reviewableRequestIds.size());
        model.addAttribute("reviewableRequestIds", reviewableRequestIds);
        model.addAttribute("firstReviewableRequestId", reviewableRequestIds.stream().findFirst().orElse(null));
        model.addAttribute("presenceRevision", presence.revision());
        model.addAttribute("nearbyTechniciansCount", presence.countAvailable());

        groups.get(false).stream().findFirst().ifPresent(request ->
                model.addAttribute("activeRequestStatus", request.getStatus()));

        Object customerName = session.getAttribute(SessionAuthConstants.AUTH_NAME);
        if (customerName != null) {
            model.addAttribute("customerName", customerName);
        }

        return "customerDashboard";
    }

    @GetMapping("/customer/request/new")
    public String createRequestPage(@RequestParam(required = false) Long service, Model model) {
        var available = serviceRepo.findByAvailableTrueOrderByNameAsc();
        var categories = java.util.Arrays.stream(ServiceCategory.values())
                .map(category -> new CategoryChoice(category.name(), category.getLabel(),
                        pricingService.quote(category.name(), "NORMAL"),
                        available.stream().filter(item -> ServiceCategory.codeOf(item.getCategory()).equals(category.name())).toList()))
                .filter(choice -> !choice.items().isEmpty())
                .toList();
        model.addAttribute("categories", categories);
        // Set when the customer arrives from a catalog item's "Book now" button.
        available.stream().filter(item -> item.getId().equals(service)).findFirst().ifPresent(item -> {
            model.addAttribute("selectedServiceId", item.getId());
            model.addAttribute("selectedCategory", ServiceCategory.codeOf(item.getCategory()));
        });
        return "createRequest";
    }

    @GetMapping("/customer/request/{id}")
    public String requestDetails(@PathVariable Long id, HttpSession session, Model model) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }

        Optional<ServiceRequest> optionalRequest = serviceRequestRepo.findById(id);
        if (optionalRequest.isEmpty()) {
            return "redirect:/customer/dashboard?error=request_not_found";
        }

        ServiceRequest request = optionalRequest.get();
        if (request.getUser() == null || !userId.equals(request.getUser().getId())) {
            return "redirect:/access-denied";
        }

        model.addAttribute("request", request);
        model.addAttribute("requestId", request.getId());
        model.addAttribute("requestTitle", "Request #" + request.getId());
        model.addAttribute("requestDescription", request.getDescription());
        model.addAttribute("requestStatus", request.getStatus());
        model.addAttribute("requestCategory", request.getCategory());
        model.addAttribute("requestUrgency", request.getUrgency());
        model.addAttribute("requestLocation", request.getLocation());
        if (request.getPriceEgp() == null) {
            request.setPriceEgp(pricingService.quote(request.getCategory(), request.getUrgency()));
            request.setPaymentStatus("UNPAID");
            serviceRequestRepo.save(request);
        }
        model.addAttribute("requestPriceEgp", request.getPriceEgp());
        model.addAttribute("due", request.getDue());
        model.addAttribute("paymentStatus", request.getPaymentStatus());
        model.addAttribute("timelineSteps", requestTimelineService.buildTimeline(request));
        model.addAttribute("nextStepTitle", requestTimelineService.nextStepTitle(request));
        model.addAttribute("nextStepDescription", requestTimelineService.nextStepDescription(request));
        if (request.getTechnician() != null) {
            model.addAttribute("technicianName", request.getTechnician().getName());
            model.addAttribute("technicianSkill", request.getTechnician().getSkill());
            model.addAttribute("technicianRating", request.getTechnician().getRating());
        }
        return "requestDetails";
    }

    @GetMapping("/customer/review/new")
    public String addReviewPage(
            @RequestParam(required = false) Long requestId,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }

        if (requestId == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Choose a completed request before adding a review.");
            return "redirect:/customer/dashboard?error=review_request_required";
        }

        Optional<ServiceRequest> optionalRequest = serviceRequestRepo.findById(requestId);
        if (optionalRequest.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Request not found.");
            return "redirect:/customer/dashboard?error=request_not_found";
        }

        ServiceRequest request = optionalRequest.get();
        if (request.getUser() == null || !userId.equals(request.getUser().getId())) {
            return "redirect:/access-denied";
        }

        if (!isReviewable(request)) {
            redirectAttributes.addFlashAttribute("errorMessage", "This request is not ready for review.");
            return "redirect:/customer/dashboard?error=review_not_available";
        }

        model.addAttribute("requestId", request.getId());
        model.addAttribute("alreadyReleased", request.getFinalTransfer() != null);
        model.addAttribute("technicianId", request.getTechnician().getId());
        model.addAttribute("technicianName", request.getTechnician().getName());
        model.addAttribute("serviceCategory", request.getCategory());
        model.addAttribute("serviceSummary", request.getCategory() + " request #" + request.getId());
        model.addAttribute("reviewMessage", "Reviewing completed request #" + request.getId());
        return "addReview";
    }

    @PostMapping("/customer/request/{id}/cancel")
    @org.springframework.transaction.annotation.Transactional
    public String cancelRequest(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        Long userId = currentUserId(session);
        if (userId == null) return "redirect:/login";
        // Locked so a technician cannot accept the job while it is being cancelled.
        ServiceRequest request = serviceRequestRepo.findLockedById(id).orElse(null);
        if (request == null || request.getUser() == null || !userId.equals(request.getUser().getId())) {
            return "redirect:/access-denied";
        }
        if (!request.canBeCancelled()) {
            flash.addFlashAttribute("errorMessage", "This request can no longer be cancelled.");
            return "redirect:/customer/request/" + id;
        }
        var technician = request.getTechnician();
        request.cancel();
        serviceRequestRepo.saveAndFlush(request);
        if (technician != null && serviceRequestRepo.findByTechnician_Id(technician.getId()).stream()
                .noneMatch(job -> ServiceRequest.ASSIGNED.equals(job.getStatus())
                        || ServiceRequest.ACCEPTED.equals(job.getStatus()))) {
            technician.setAvailable(true);
        }
        if (request.getRefundAmount().signum() > 0) {
            flash.addFlashAttribute("refundAmount", request.getRefundAmount());
        } else {
            flash.addFlashAttribute("successMessage", "Request cancelled successfully.");
        }
        return "redirect:/customer/dashboard";
    }

    @PostMapping("/customer/request/new")
    public String createRequest(@ModelAttribute ServiceRequestDTO dto, HttpSession session, RedirectAttributes redirectAttributes,
                                @RequestParam(required = false) List<org.springframework.web.multipart.MultipartFile> photos,
                                @RequestParam(required = false) Long serviceId) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }
        if (!hasText(dto.getDescription()) || !hasText(dto.getCategory()) || !hasText(dto.getLocation()) || !hasText(dto.getUrgency())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Please complete all request fields.");
            return "redirect:/customer/request/new?error=invalid_request";
        }

        Optional<User> optionalUser = userRepo.findById(userId);
        if (optionalUser.isEmpty()) {
            session.invalidate();
            return "redirect:/login?error=session_expired";
        }

        ServiceRequest request = new ServiceRequest();
        request.setDescription(dto.getDescription().trim());
        request.setCategory(dto.getCategory().trim());
        request.setLocation(dto.getLocation().trim());
        request.setUrgency(dto.getUrgency().trim());
        String category = ServiceCategory.find(request.getCategory()).map(Enum::name).orElse("");
        var items = serviceRepo.findByAvailableTrueOrderByNameAsc().stream()
                .filter(service -> ServiceCategory.codeOf(service.getCategory()).equals(category))
                .toList();
        if (items.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Please choose an available service category.");
            return "redirect:/customer/request/new?error=service_unavailable";
        }
        request.setCategory(category);
        // The specific item is optional. Without one, the standard category price applies.
        if (serviceId != null) {
            var item = items.stream().filter(service -> service.getId().equals(serviceId)).findFirst().orElse(null);
            if (item == null) {
                redirectAttributes.addFlashAttribute("errorMessage", "That item does not belong to the chosen category.");
                return "redirect:/customer/request/new?error=service_unavailable";
            }
            // The item name goes in front of the description so the technician sees it.
            String description = item.getName() + ": " + request.getDescription();
            if (description.length() > 255) {
                redirectAttributes.addFlashAttribute("errorMessage", "Please shorten the description.");
                return "redirect:/customer/request/new?error=invalid_request";
            }
            request.setDescription(description);
            request.setSelectedServiceBasePrice(item.getBasePrice());
        }
        request.setUser(optionalUser.get());

        try {
            request.attachPhotos(com.fix.fixnow.service.PhotoUploads.read(photos));
            ServiceRequest savedRequest = customerService.createRequest(request);
            return "redirect:/customer/request/" + savedRequest.getId() + "/payment";
        } catch (com.fix.fixnow.exception.BadRequestException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/customer/request/new";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not create request. Please try again.");
            return "redirect:/customer/request/new?error=request_failed";
        }
    }

    @PostMapping("/customer/review/new")
    public String addReview(@ModelAttribute ReviewDTO dto, HttpSession session, RedirectAttributes redirectAttributes) {
        Long userId = currentUserId(session);
        if (userId == null) {
            return "redirect:/login";
        }
        String comment = dto.getComment() == null ? "" : dto.getComment().strip();
        if (dto.getRequestId() == null || dto.getRating() < 1 || dto.getRating() > 5 || comment.length() > 255) {
            redirectAttributes.addFlashAttribute("errorMessage", "Please choose a completed request and provide a valid review.");
            return "redirect:/customer/dashboard?error=invalid_review";
        }

        Optional<User> optionalUser = userRepo.findById(userId);
        if (optionalUser.isEmpty()) {
            session.invalidate();
            return "redirect:/login?error=session_expired";
        }

        Optional<ServiceRequest> optionalRequest = serviceRequestRepo.findById(dto.getRequestId());
        if (optionalRequest.isEmpty()) {
            return "redirect:/customer/dashboard?error=request_not_found";
        }

        ServiceRequest serviceRequest = optionalRequest.get();
        if (serviceRequest.getUser() == null || !userId.equals(serviceRequest.getUser().getId())) {
            return "redirect:/access-denied";
        }
        if (!isReviewable(serviceRequest)) {
            return "redirect:/customer/dashboard?error=review_not_available";
        }

        Review review = new Review();
        review.setRating(dto.getRating());
        review.setComment(comment);
        review.setUser(optionalUser.get());
        review.setTechnician(serviceRequest.getTechnician());
        review.setRequest(serviceRequest);

        try {
            customerService.addReview(review);
            redirectAttributes.addFlashAttribute("successMessage", "Review submitted successfully.");
            return "redirect:/customer/dashboard?success=review_submitted";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not submit review. Please try again.");
            return "redirect:/customer/dashboard?error=review_failed";
        }
    }

    public record CategoryChoice(String code, String label, java.math.BigDecimal price,
                                 List<com.fix.fixnow.model.Service> items) {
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

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private boolean isReviewable(ServiceRequest request) {
        return request != null &&
                ServiceRequest.COMPLETED.equals(request.getStatus()) &&
                "PAID".equals(request.getPaymentStatus()) &&
                request.getTechnician() != null &&
                request.getId() != null &&
                !reviewRepo.existsByRequest_Id(request.getId());
    }
}
