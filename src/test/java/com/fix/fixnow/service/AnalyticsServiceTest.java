package com.fix.fixnow.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnalyticsServiceTest {
    @Test
    void emptyRangeGivesZeros() {
        var summary = AnalyticsService.summarize(List.of(), List.of(), LocalDate.now(), LocalDate.now());
        assertEquals(0, summary.orders());
        assertEquals(0.0, summary.conversionRate());
        assertEquals(0, summary.repeatCustomers());
    }
}
