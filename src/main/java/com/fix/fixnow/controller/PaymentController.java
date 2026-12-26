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
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ResponseBody;
import com.fix.fixnow.service.CustomerService;

@Controller
public class PaymentController {
    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);
    private final ServiceRequestRepo requests;
    private final PaymobService paymob;

    private final CustomerService customers;

    public PaymentController(ServiceRequestRepo requests, PaymobService paymob, CustomerService customers) {
        this.customers = customers;
        this.requests = requests;
        this.paymob = paymob;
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
        if (!request.isPayable()) return "redirect:/customer/request/" + id;
        model.addAttribute("request", request);
        model.addAttribute("requestPriceEgp", request.getDue());
        model.addAttribute("cards", paymob.supportsCards());
        model.addAttribute("saved", request.getUser().getCardToken() != null);
        model.addAttribute("resume", request.activeCheckout() != null);
        model.addAttribute("expired", request.checkoutExpired());
        return "paymentPage";
    }

    @Transactional
    @PostMapping(value = "/customer/request/{id}/payment", params = "!check")
    public String startPayment(@PathVariable Long id, HttpSession session, RedirectAttributes attributes,
                               jakarta.servlet.http.HttpServletRequest httpRequest,
                               @RequestParam(defaultValue = "false") boolean saveCard,
                               @RequestParam(defaultValue = "false") boolean useCard,
                               @RequestParam(defaultValue = "false") boolean forget) {
        Long userId = currentUserId(session);
        ServiceRequest request = requests.findLockedById(id).orElse(null);
        if (userId == null || request == null || !userId.equals(request.getUser().getId()))
            return "redirect:/access-denied";
        if (!request.isPayable()) return "redirect:/customer/request/" + id;
        String page = "redirect:/customer/request/" + id + "/payment";
        if (forget) {
            request.getUser().forgetCard();
            return page;
        }
        if (request.activeCheckout() != null) return "redirect:" + request.activeCheckout();
        if (request.checkoutExpired()) {
            attributes.addFlashAttribute("errorMessage", "Checkout expired. Check payment status before paying again.");
            return page;
        }
        try {
            String url = paymob.createPaymentUrl(request, useCard, httpRequest.getServerName());
            request.rememberCheckout(url);
            if (saveCard && paymob.supportsCards()) request.getUser().requestCardSave(request.getPaymobOrderId());
            return "redirect:" + url;
        } catch (RuntimeException ex) {
            String message = ex instanceof PaymobService.CheckoutException ? ex.getMessage()
                    : "Could not start checkout. Ask support to check request #" + id + ".";
            log.warn("Checkout failed for request {} ({}): {}", id,
                    org.springframework.core.NestedExceptionUtils.getMostSpecificCause(ex).getClass().getSimpleName(), message);
            attributes.addFlashAttribute("errorMessage", message);
            return page;
        }
    }

    @PostMapping(value = "/customer/request/{id}/payment", params = "check")
    public String checkPayment(@PathVariable Long id, HttpSession session, RedirectAttributes flash) {
        Long userId = currentUserId(session);
        if (userId == null) return "redirect:/login";
        String order = requests.outstandingOrder(id, userId).orElse(null);
        String page = "redirect:/customer/request/" + id + "/payment";
        if (order == null) return requests.findById(id)
                .filter(job -> userId.equals(job.getUser().getId()))
                .map(ServiceRequest::getPaymobOrderId)
                .map(paidOrder -> paymentDestination(userId, paidOrder)).orElse(page);

        // Keep the database unlocked while Paymob responds. The callback can win this race.
        PaymobService.Inquiry result;
        try {
            result = paymob.inquire(order);
        } catch (RuntimeException ex) {
            log.warn("Payment inquiry failed for request {} ({})", id, ex.getClass().getSimpleName());
            flash.addFlashAttribute("errorMessage", "Paymob lookup unavailable. Check again later without resubmitting payment.");
            return page;
        }
        if (result.declined()) {
            boolean cleared = customers.clearDeclinedCheckout(id, userId, order, result.amountCents());
            flash.addFlashAttribute("errorMessage", cleared
                    ? result.message() + " Close the old Paymob tab. You can start a new checkout here."
                    : "The order has changed. Check its current status before paying again.");
            return page;
        }
        if (result.amountCents() != null && customers.confirmPayment(order, result.amountCents())) {
            flash.addFlashAttribute("successMessage", "Payment confirmed by Paymob.");
            return paymentDestination(userId, order);
        }
        flash.addFlashAttribute("errorMessage", result.message() == null
                ? "The payment amount did not match. Contact support before paying again." : result.message());
        return page;
    }

    @Transactional
    @GetMapping("/payment/paymob/callback")
    public String callback(@RequestParam Map<String, String> params, RedirectAttributes flash, HttpSession session) {
        if (settle(params)) {
            flash.addFlashAttribute("successMessage", "Payment confirmed by Paymob.");
            return paymentDestination(currentUserId(session), params.get("order"));
        }
        flash.addFlashAttribute("errorMessage", "Payment was not confirmed. Use Check payment status before trying again.");
        return "redirect:/customer/dashboard";
    }

    @Transactional
    @PostMapping("/payment/paymob/callback")
    @ResponseBody
    public org.springframework.http.ResponseEntity<Void> webhook(@RequestBody JsonNode body, @RequestParam String hmac) {
        JsonNode obj = body.path("obj");
        if ("TOKEN".equals(body.path("type").asText())) {
            if (!paymob.validToken(obj, hmac)) return org.springframework.http.ResponseEntity.badRequest().build();
            String order = obj.path("order_id").asText();
            requests.findByPaymobOrderId(order).or(() -> requests.findByDepositOrderId(order))
                    .ifPresent(r -> r.getUser().saveCard(order, obj.path("token").asText()));
        } else {
            Map<String, String> params = new java.util.HashMap<>();
            obj.properties().forEach(e -> params.put(e.getKey(), e.getValue().asText("")));
            params.put("order", obj.path("order").path("id").asText());
            for (String key : java.util.List.of("pan", "sub_type", "type"))
                params.put("source_data." + key, obj.path("source_data").path(key).asText(""));
            params.put("hmac", hmac);
            if (!settle(params)) return org.springframework.http.ResponseEntity.badRequest().build();
        }
        return org.springframework.http.ResponseEntity.ok().build();
    }

    private boolean settle(Map<String, String> params) {
        String order = params.get("order");
        if (order == null || order.isBlank() || !"true".equals(params.get("success"))
                || !"EGP".equals(params.get("currency")) || !"false".equals(params.get("pending"))
                || !"false".equals(params.get("is_refunded")) || !"false".equals(params.get("is_voided"))
                || !"false".equals(params.get("is_auth")) || !"false".equals(params.get("error_occured"))
                || !paymob.isValidCallback(params)) return false;
        return customers.confirmPayment(order, params.get("amount_cents"));
    }

    private String paymentDestination(Long userId, String order) {
        if (userId == null) return "redirect:/customer/dashboard";
        return requests.reviewablePayment(userId, order)
                .map(id -> "redirect:/customer/review/new?requestId=" + id)
                .orElse("redirect:/customer/dashboard");
    }

    private Long currentUserId(HttpSession session) {
        Object value = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        return value instanceof Number number ? number.longValue() : null;
    }
}
