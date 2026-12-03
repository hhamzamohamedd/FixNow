package com.fix.fixnow.config;

import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;

/** Keeps a customer in checkout until every completed job has been paid. */
@Component
public class PaymentGateInterceptor implements HandlerInterceptor {
    private final ServiceRequestRepo serviceRequestRepo;

    public PaymentGateInterceptor(ServiceRequestRepo serviceRequestRepo) {
        this.serviceRequestRepo = serviceRequestRepo;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (isPaymentRoute(request)) {
            return true;
        }

        Long userId = currentUserId(request);
        if (userId == null) {
            return true;
        }

        Optional<ServiceRequest> unpaidCompletedRequest = serviceRequestRepo
                .findFirstByUser_IdAndStatusAndPaymentStatusNot(userId, ServiceRequest.COMPLETED, "PAID");
        if (unpaidCompletedRequest.isPresent()) {
            response.sendRedirect(request.getContextPath() + "/customer/request/"
                    + unpaidCompletedRequest.get().getId() + "/payment");
            return false;
        }
        return true;
    }

    private boolean isPaymentRoute(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.matches("/customer/request/\\d+/payment/?");
    }

    private Long currentUserId(HttpServletRequest request) {
        Object value = request.getSession(false) == null
                ? null
                : request.getSession(false).getAttribute(SessionAuthConstants.AUTH_USER_ID);
        return value instanceof Number number ? number.longValue() : null;
    }
}
