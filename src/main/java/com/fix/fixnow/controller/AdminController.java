package com.fix.fixnow.controller;

import com.fix.fixnow.repository.ReviewRepo;
import com.fix.fixnow.repository.MessageRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.model.Message;
import com.fix.fixnow.model.Review;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.DispatchService;
import com.fix.fixnow.service.EarningsPreview;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import java.util.Comparator;
import java.util.stream.Collectors;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import com.fix.fixnow.dto.AnalyticsDay;
import com.fix.fixnow.model.PageView;
import com.fix.fixnow.repository.PageViewRepo;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final DispatchService dispatchService;
    private final UserRepo userRepo;
    private final TechnicianRepo technicianRepo;
    private final ServiceRequestRepo serviceRequestRepo;
    private final ReviewRepo reviewRepo;
    private final MessageRepo messageRepo;
    private final com.fix.fixnow.repository.ModerationRepo moderation;
    private final PageViewRepo pageViewRepo;

    public AdminController(
            DispatchService dispatchService,
            UserRepo userRepo,
            TechnicianRepo technicianRepo,
            ServiceRequestRepo serviceRequestRepo,
            ReviewRepo reviewRepo,
            MessageRepo messageRepo, com.fix.fixnow.repository.ModerationRepo moderation, PageViewRepo pageViewRepo
    ) {
        this.dispatchService = dispatchService;
        this.userRepo = userRepo;
        this.technicianRepo = technicianRepo;
        this.serviceRequestRepo = serviceRequestRepo;
        this.reviewRepo = reviewRepo;
        this.messageRepo = messageRepo;
        this.moderation = moderation;
        this.pageViewRepo = pageViewRepo;
    }

    @GetMapping("/dashboard")
    public String dashboard(HttpSession session, Model model,
            @RequestParam(defaultValue = "false") boolean preview,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (session.getAttribute(SessionAuthConstants.AUTH_USER_ID) == null) {
            return "redirect:/login";
        }

        Object adminName = session.getAttribute(SessionAuthConstants.AUTH_NAME);
        if (adminName != null) {
            model.addAttribute("adminName", adminName);
        }
        var accounts = userRepo.findAll();
        model.addAttribute("accounts", accounts);
        model.addAttribute("moderationHistory", moderation.findAllByOrderByIdDesc());
        model.addAttribute("usersCount", accounts.size());
        model.addAttribute("profiles", technicianRepo.findAll().stream()
                .filter(t -> t.getUser() != null)
                .collect(Collectors.toMap(t -> t.getUser().getId(), t -> t)));
        model.addAttribute("pendingProfiles", technicianRepo.findAll().stream()
                .filter(t -> t.getUser() != null && (t.getPendingName() != null || t.getPendingSkill() != null
                        || t.getPendingDescription() != null || t.getUser().getPendingName() != null
                        || t.getUser().getPendingPhone() != null)).toList());
        model.addAttribute("techniciansCount", technicianRepo.count());
        model.addAttribute("requestsCount", serviceRequestRepo.count());
        model.addAttribute("reviewsCount", reviewRepo.count());
        var allRequests = serviceRequestRepo.findAll().stream()
                .sorted(Comparator.comparing(ServiceRequest::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        var allReviews = reviewRepo.findAll().stream()
                .sorted(Comparator.comparing(Review::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        var recentMessages = messageRepo.findAll().stream()
                .sorted(Comparator.comparing(Message::getTimestamp, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Cairo"));
        var reportJobs = preview ? EarningsPreview.bookings(today) : allRequests;
        model.addAttribute("preview", preview);
        LocalDate start = from == null ? today.withDayOfMonth(1) : from;
        LocalDate end = to == null ? today : to;
        model.addAttribute("from", start.toString());
        model.addAttribute("to", end.toString());
        model.addAttribute("yearStart", today.withDayOfYear(1).toString());
        java.util.function.Predicate<LocalDate> inRange = date ->
                date != null && !date.isBefore(start) && !date.isAfter(end);
        BigDecimal paidRevenue = BigDecimal.ZERO;
        BigDecimal earned = BigDecimal.ZERO;
        BigDecimal technicianNet = BigDecimal.ZERO;
        long paidTransactions = 0;
        for (ServiceRequest job : reportJobs) {
            if (inRange.test(job.getDepositDate())) {
                paidRevenue = paidRevenue.add(job.getDeposit());
                paidTransactions++;
            }
            if (inRange.test(job.getPaidDate())) {
                paidRevenue = paidRevenue.add(job.getBalance());
                paidTransactions++;
            }
            if (inRange.test(job.getEarnedDate())) {
                earned = earned.add(job.getCommission());
                technicianNet = technicianNet.add(job.getTechnicianNet());
            }
        }
        model.addAttribute("held", reportJobs.stream()
                .map(ServiceRequest::getHeldAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("rangeError", start.isAfter(end));
        model.addAttribute("earned", earned);
        model.addAttribute("technicianNet", technicianNet);
        model.addAttribute("allRequests", allRequests);
        model.addAttribute("allReviews", allReviews);
        model.addAttribute("payoutReviews", allReviews.stream()
                .filter(review -> review.getRequest() != null)
                .collect(Collectors.toMap(review -> review.getRequest().getId(), review -> review, (a, b) -> a)));
        model.addAttribute("heldCount", allRequests.stream().filter(ServiceRequest::isPayoutOnHold).count());
        model.addAttribute("recentMessages", recentMessages);
        model.addAttribute("paidTransactions", paidTransactions);
        model.addAttribute("paidRevenue", paidRevenue);
        model.addAttribute("activityCount", allRequests.size() + allReviews.size() + recentMessages.size());
        var pendingRequests = dispatchService.getPendingRequests();
        Map<Long, ?> matchingTechniciansByRequestId = pendingRequests.stream()
                .collect(Collectors.toMap(
                        request -> request.getId(),
                        dispatchService::getAvailableTechniciansForRequest
                ));
        model.addAttribute("pendingRequests", pendingRequests);
        model.addAttribute("availableTechnicians", dispatchService.getAvailableTechnicians());
        model.addAttribute("matchingTechniciansByRequestId", matchingTechniciansByRequestId);
        model.addAttribute("systemStatus", "Ready for dispatch");

        addAnalytics(model, allRequests, allReviews);
        return "adminDashboard";
    }

    @PostMapping("/profile/{id}/approve")
    @org.springframework.transaction.annotation.Transactional
    public String approveProfile(@PathVariable Long id, RedirectAttributes flash) {
        var tech = technicianRepo.findById(id).orElse(null);
        if (tech == null || tech.getUser() == null) {
            flash.addFlashAttribute("errorMessage", "Profile change no longer exists.");
            return "redirect:/admin/dashboard";
        }
        var user = tech.getUser();
        if (tech.getPendingName() != null) { tech.setName(tech.getPendingName()); user.setName(tech.getPendingName()); }
        if (tech.getPendingSkill() != null) tech.setSkill(tech.getPendingSkill());
        if (tech.getPendingDescription() != null) tech.setDescription(tech.getPendingDescription());
        if (user.getPendingPhone() != null) user.setPhone(user.getPendingPhone());
        tech.setPendingName(null); tech.setPendingSkill(null); tech.setPendingDescription(null);
        user.setPendingName(null); user.setPendingPhone(null);
        technicianRepo.save(tech); userRepo.save(user);
        flash.addFlashAttribute("successMessage", "Technician profile changes approved.");
        return "redirect:/admin/dashboard#accounts";
    }

    private void addAnalytics(Model model, List<ServiceRequest> requests, List<Review> reviews) {
        ZoneId cairo = ZoneId.of("Africa/Cairo");
        LocalDate today = LocalDate.now(cairo);
        Instant todayStart = today.atStartOfDay(cairo).toInstant();
        Instant monthStart = today.withDayOfMonth(1).atStartOfDay(cairo).toInstant();
        List<PageView> monthViews = pageViewRepo.findByViewedAtGreaterThanEqualOrderByViewedAtDesc(monthStart);
        model.addAttribute("viewsToday", pageViewRepo.countByViewedAtGreaterThanEqual(todayStart));
        model.addAttribute("visitorsToday", pageViewRepo.countDistinctVisitorIdByViewedAtGreaterThanEqual(todayStart));
        model.addAttribute("viewsThisMonth", monthViews.size());
        model.addAttribute("visitorsThisMonth", monthViews.stream().map(PageView::getVisitorId).distinct().count());

        long monthRequests = requests.stream().filter(r -> r.getId() != null).count();
        long completed = requests.stream().filter(r -> ServiceRequest.COMPLETED.equals(r.getStatus())).count();
        model.addAttribute("completedRequests", completed);
        model.addAttribute("conversionRate", monthViews.isEmpty() ? 0 : Math.round(monthRequests * 1000.0 / monthViews.stream().map(PageView::getVisitorId).distinct().count()) / 10.0);
        model.addAttribute("averageRating", reviews.isEmpty() ? 0 : Math.round(reviews.stream().mapToInt(Review::getRating).average().orElse(0) * 10) / 10.0);
        model.addAttribute("topPages", monthViews.stream().collect(Collectors.groupingBy(PageView::getPath, Collectors.counting()))
                .entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(5)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new)));

        DateTimeFormatter label = DateTimeFormatter.ofPattern("EEE").withZone(cairo);
        java.util.ArrayList<AnalyticsDay> daily = new java.util.ArrayList<>();
        for (int offset = 6; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            Instant start = day.atStartOfDay(cairo).toInstant();
            Instant end = day.plusDays(1).atStartOfDay(cairo).toInstant();
            var dayViews = monthViews.stream().filter(v -> !v.getViewedAt().isBefore(start) && v.getViewedAt().isBefore(end)).toList();
            daily.add(new AnalyticsDay(label.format(start), dayViews.size(), dayViews.stream().map(PageView::getVisitorId).distinct().count()));
        }
        model.addAttribute("dailyAnalytics", daily);
    }

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/manage/request/{id}/warning")
    public String warnTechnician(@PathVariable Long id, @RequestParam String message, RedirectAttributes flash,
                                 HttpSession session) {
        ServiceRequest job = serviceRequestRepo.findLockedById(id).orElse(null);
        if (job == null || job.getTechnician() == null) {
            flash.addFlashAttribute("errorMessage", "The job or technician is no longer available.");
        } else if (job.getWarning() != null) {
            flash.addFlashAttribute("errorMessage", "A warning was already sent for this job.");
        } else {
            Integer rating = reviewRepo.findByRequest_Id(id).stream()
                    .filter(review -> review.getTechnician().getId().equals(job.getTechnician().getId()))
                    .map(Review::getRating).findFirst().orElse(job.getCheckoutRating());
            if (job.issueWarning(message.strip(), rating)) {
                moderation.save(new com.fix.fixnow.model.ModerationEvent(
                        (Long) session.getAttribute(SessionAuthConstants.AUTH_USER_ID),
                        com.fix.fixnow.model.ModerationEvent.Action.JOB_WARNING, job.getTechnician().getUser(),
                        job, null, message.strip()));
                flash.addFlashAttribute("successMessage", "Private warning sent to " + job.getTechnician().getName()
                        + " for job #" + id + ". Payout unchanged.");
            } else {
                flash.addFlashAttribute("errorMessage", "Warnings require a completed job rated 1–3 stars and a message of 1–500 characters.");
            }
        }
        return "redirect:/admin/dashboard";
    }

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/request/{id}/payout-approve")
    public String approvePayout(@PathVariable Long id,
                                @RequestParam String deductionAmount,
                                @RequestParam(required = false) BigDecimal customDeductionAmount,
                                @RequestParam(required = false, defaultValue = "") String reason,
                                RedirectAttributes flash) {
        BigDecimal amount = null;
        try {
            amount = "custom".equalsIgnoreCase(deductionAmount) ? customDeductionAmount : new BigDecimal(deductionAmount);
        } catch (NumberFormatException ignored) { }
        final BigDecimal selectedAmount = amount;
        boolean approved = selectedAmount != null && serviceRequestRepo.findLockedById(id)
                .map(job -> job.approvePayout(selectedAmount, reason, "ADMIN-PAYOUT-" + id + "-" + System.currentTimeMillis()))
                .orElse(false);
        flash.addFlashAttribute(approved ? "successMessage" : "errorMessage",
                approved ? "Payout approved and transfer recorded for job #" + id
                        : "Payout approval failed. Choose 0, 20, 30, 50 EGP, or a valid custom amount; provide a reason when deducting.");
        return "redirect:/admin/dashboard#transfers";
    }

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/request/{id}/transfer")
    public String transfer(@PathVariable Long id, @RequestParam BigDecimal amount,
                           @RequestParam String reference, @RequestParam boolean finalPayment,
                           RedirectAttributes flash) {
        boolean recorded = serviceRequestRepo.findLockedById(id)
                .map(job -> job.recordTransfer(amount, reference.strip(), finalPayment)).orElse(false);
        flash.addFlashAttribute("transferMessage", recorded ? "Transfer recorded for job #" + id
                : "Transfer not recorded. Check the current amount and reference for job #" + id);
        return "redirect:/admin/dashboard#transfers";
    }

    @PostMapping("/request/{requestId}/assign/{technicianId}")
    public String assignTechnician(@PathVariable Long requestId, @PathVariable Long technicianId, RedirectAttributes redirectAttributes) {
        try {
            dispatchService.assignTechnician(requestId, technicianId);
            redirectAttributes.addFlashAttribute("successMessage", "Technician assigned successfully.");
            return "redirect:/admin/dashboard?success=technician_assigned";
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Could not assign technician: " + ex.getMessage());
            return "redirect:/admin/dashboard?error=assign_failed";
        }
    }
}
