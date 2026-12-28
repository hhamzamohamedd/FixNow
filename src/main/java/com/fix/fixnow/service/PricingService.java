package com.fix.fixnow.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

@Service
public class PricingService {
    private static final Map<String, BigDecimal> BASE_PRICES = Map.of(
            "PLUMBING", BigDecimal.valueOf(500),
            "ELECTRICITY", BigDecimal.valueOf(450),
            "AC_REPAIR", BigDecimal.valueOf(600),
            "LOCKSMITH", BigDecimal.valueOf(350),
            "APPLIANCE", BigDecimal.valueOf(550),
            "GENERAL", BigDecimal.valueOf(300)
    );

    public BigDecimal quote(String category, String urgency) {
        BigDecimal base = BASE_PRICES.getOrDefault(category == null ? "" : category.toUpperCase(), BigDecimal.valueOf(500));
        BigDecimal multiplier = switch (urgency == null ? "NORMAL" : urgency.toUpperCase()) {
            case "URGENT" -> BigDecimal.valueOf(1.25);
            case "EMERGENCY" -> BigDecimal.valueOf(1.50);
            default -> BigDecimal.ONE;
        };
        return base.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
    }
    public BigDecimal quote(BigDecimal base, String urgency) {
        BigDecimal multiplier = switch (urgency == null ? "NORMAL" : urgency.toUpperCase()) {
            case "URGENT" -> BigDecimal.valueOf(1.25);
            case "EMERGENCY" -> BigDecimal.valueOf(1.50);
            default -> BigDecimal.ONE;
        };
        return base.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
    }
}
