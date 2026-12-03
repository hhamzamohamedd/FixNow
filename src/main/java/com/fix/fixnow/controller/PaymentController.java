package com.fix.fixnow.controller;

import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import com.fix.fixnow.service.PaymobService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;

@Controller
public class PaymentController {
    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);
    private final ServiceRequestRepo requests;
    private final PaymobService paymob;

    public PaymentController(ServiceRequestRepo requests, PaymobService paymob) {
        this.requests = requests;
        this.paymob = paymob;
    }

    @PostMapping("/customer/request/{id}/payment")
    public String startPaymentPost(@PathVariable Long id, HttpSession session, RedirectAttributes attributes) {
        return startPayment(id, session, attributes);
    }

    @GetMapping("/customer/request/{id}/payment")
    public String paymentPage(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes attributes) {
        Long userId = currentUserId(session);
        ServiceRequest request = requests.findById(id).orElse(null);
        if (userId == null) return "redirect:/login";
        if (request == null || request.getUser() == null || !userId.equals(request.getUser().getId())) {
            return "redirect:/access-denied";
        }
        if ("PAID".equals(request.getPaymentStatus())) {
            return "redirect:/customer/request/" + id;
        }
        if (!ServiceRequest.COMPLETED.equals(request.getStatus())
                || request.getPriceEgp() == null || request.getPriceEgp().signum() <= 0) {
            attributes.addFlashAttribute("errorMessage", "Payment is available after the service is completed and priced.");
            return "redirect:/customer/request/" + id;
        }
        model.addAttribute("request", request);
        model.addAttribute("requestPriceEgp", request.getPriceEgp());
        return "paymentPage";
    }

    private String startPayment(Long id, HttpSession session, RedirectAttributes attributes) {
        Long userId = currentUserId(session);
        ServiceRequest request = requests.findById(id).orElse(null);
        if (userId == null) return "redirect:/login";
        if (request == null || request.getUser() == null || !userId.equals(request.getUser().getId())) return "redirect:/access-denied";
        if ("PAID".equals(request.getPaymentStatus())) return "redirect:/customer/request/" + id;
        if (!ServiceRequest.COMPLETED.equals(request.getStatus()) || request.getPriceEgp() == null || request.getPriceEgp().signum() <= 0) {
            attributes.addFlashAttribute("errorMessage", "Payment is available after the service is completed and priced.");
            return "redirect:/customer/request/" + id;
        }
        try {
            String url = paymob.createPaymentUrl(request);
            requests.save(request);
            return "redirect:" + url;
        } catch (RuntimeException ex) {
            log.warn("Could not create Paymob checkout for request {}: {}", id, ex.getMessage());
            attributes.addFlashAttribute("errorMessage", "Paymob checkout could not be started: " + safeMessage(ex));
            return "redirect:/customer/request/" + id + "/payment";
        }
    }

    private String safeMessage(RuntimeException ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return "check the server log for details";
        }
        return message.length() > 180 ? message.substring(0, 180) : message;
    }

    @GetMapping("/payment/paymob/callback")
    public String callback(@RequestParam Map<String, String> params,
                           RedirectAttributes attributes) {
        ServiceRequest request = requests.findByPaymobOrderId(params.get("order")).orElse(null);
        boolean accepted = request != null
                && "true".equalsIgnoreCase(params.get("success"))
                && paymob.isValidCallback(params);

        if (accepted) {
            request.setPaymentStatus("PAID");
            requests.save(request);
            attributes.addFlashAttribute("successMessage", "Payment completed successfully.");
            return "redirect:/customer/request/" + request.getId();
        }

        attributes.addFlashAttribute("errorMessage", "Payment was not accepted. Please try again.");
        if (request != null) {
            return "redirect:/customer/request/" + request.getId();
        }
        return "redirect:/customer/dashboard";
    }

    private Long currentUserId(HttpSession session) {
        Object value = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        return value instanceof Number number ? number.longValue() : null;
    }
}
