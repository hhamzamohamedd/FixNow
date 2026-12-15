package com.fix.fixnow.controller;

import com.fix.fixnow.model.DemoCard;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.UserRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.CustomerService;
import jakarta.servlet.http.HttpSession;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.UUID;

@Controller
@ConditionalOnProperty(name = "fixnow.payment.mode", havingValue = "demo", matchIfMissing = true)
@RequestMapping("/customer")
public class DemoPaymentController {
    private final ServiceRequestRepo requests;
    private final CustomerService customers;
    private final UserRepo users;

    public DemoPaymentController(ServiceRequestRepo requests, CustomerService customers, UserRepo users) {
        this.requests = requests;
        this.customers = customers;
        this.users = users;
    }

    private record Review(Long owner, String stage, BigDecimal amount, DemoCard card, boolean save, boolean saved,
                          String nonce) implements java.io.Serializable {}

    private boolean owns(ServiceRequest job, HttpSession session) {
        return job != null && job.getUser().getId().equals(session.getAttribute(SessionAuthConstants.AUTH_USER_ID));
    }

    @GetMapping("/wallet")
    public String wallet(Model model, HttpSession session) {
        User user = users.findById((Long) session.getAttribute(SessionAuthConstants.AUTH_USER_ID)).orElseThrow();
        model.addAttribute("wallet", true);
        model.addAttribute("cards", DemoCard.values());
        model.addAttribute("saved", user.getDemoCard());
        return "demoCheckout";
    }

    @Transactional
    @PostMapping("/wallet")
    public String updateWallet(HttpSession session, @RequestParam(required = false) DemoCard card,
                               @RequestParam String action, RedirectAttributes flash) {
        User user = users.findById((Long) session.getAttribute(SessionAuthConstants.AUTH_USER_ID)).orElseThrow();
        if ("remove".equals(action)) user.setDemoCard(null);
        else if ("save".equals(action) && card != null) user.setDemoCard(card);
        else return "redirect:/customer/wallet";
        flash.addFlashAttribute("successMessage", user.getDemoCard() == null ? "Demo card removed." : "Demo card saved.");
        return "redirect:/customer/dashboard";
    }

    @GetMapping("/request/{id}/payment")
    public String page(@PathVariable Long id, HttpSession session, Model model) {
        ServiceRequest job = requests.findById(id).orElse(null);
        if (!owns(job, session)) return "redirect:/access-denied";
        if (!job.isPayable() && job.getDemoReceipt() == null) return "redirect:/customer/request/" + id;
        model.addAttribute("job", job);
        model.addAttribute("wallet", false);
        model.addAttribute("cards", DemoCard.values());
        model.addAttribute("saved", job.getUser().getDemoCard());
        model.addAttribute("receipt", !job.isPayable());
        return "demoCheckout";
    }

    @Transactional
    @PostMapping("/request/{id}/payment")
    public String payment(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes flash,
                          @RequestParam String action, @RequestParam(required = false) DemoCard card,
                          @RequestParam(defaultValue = "false") boolean save,
                          @RequestParam(defaultValue = "false") boolean saved,
                          @RequestParam(defaultValue = "") String rating,
                          @RequestParam(defaultValue = "") String comment,
                          @RequestParam(defaultValue = "") String nonce) {
        ServiceRequest job = requests.findLockedById(id).orElse(null);
        if (!owns(job, session)) return "redirect:/access-denied";
        String page = "redirect:/customer/request/" + id + "/payment";
        if (!job.isPayable()) return page;
        String key = "demo.review." + id;
        if ("review".equals(action)) {
            DemoCard choice = saved ? job.getUser().getDemoCard() : card;
            if (choice == null) {
                flash.addFlashAttribute("errorMessage", "Select a demo card first.");
                return page;
            }
            String token = UUID.randomUUID().toString();
            session.setAttribute(key, new Review(job.getUser().getId(), job.getStatus(), job.getDue(), choice, save && !saved, saved, token));
            model.addAttribute("wallet", false);
            model.addAttribute("receipt", false);
            model.addAttribute("job", job);
            model.addAttribute("choice", choice);
            model.addAttribute("nonce", token);
            return "demoCheckout";
        }
        if (!"confirm".equals(action) || !(session.getAttribute(key) instanceof Review review)
                || !review.nonce().equals(nonce) || !review.owner().equals(job.getUser().getId())
                || !review.stage().equals(job.getStatus()) || review.amount().compareTo(job.getDue()) != 0
                || (review.saved() && review.card() != job.getUser().getDemoCard())) {
            flash.addFlashAttribute("errorMessage", "Checkout changed. Review your card and total again.");
            return page;
        }
        boolean finalPayment = ServiceRequest.COMPLETED.equals(job.getStatus());
        if (finalPayment && (!rating.matches("[0-5]") || comment.strip().length() > 255)) {
            flash.addFlashAttribute("errorMessage", "Choose 1 to 5 stars or skip the review. Comments can be up to 255 characters.");
            return page;
        }
        customers.payInDemo(job, review.card(), review.save(), finalPayment ? Integer.parseInt(rating) : 0, comment.strip());
        session.removeAttribute(key);
        return page;
    }
}
