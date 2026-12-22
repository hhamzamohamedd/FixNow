package com.fix.fixnow.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final PaymentGateInterceptor paymentGateInterceptor;

    public WebConfig(PaymentGateInterceptor paymentGateInterceptor) {
        this.paymentGateInterceptor = paymentGateInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Require the final balance before any customer page can be used. The payment route
        // itself remains accessible so the customer can settle the outstanding balance.
        registry.addInterceptor(paymentGateInterceptor).addPathPatterns("/customer/**");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // Legacy path: no controller serves this view with a model; send users to dashboard.
        registry.addRedirectViewController("/customer/request/details", "/customer/dashboard");
    }
}
