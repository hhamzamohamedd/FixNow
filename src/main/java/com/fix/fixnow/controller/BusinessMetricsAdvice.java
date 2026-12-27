package com.fix.fixnow.controller;

import com.fix.fixnow.repository.PageViewRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.service.AnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.ZoneId;

/** Adds "business" metrics to the admin dashboard, using the same dates as the finance report. */
@ControllerAdvice(assignableTypes = AdminController.class)
public class BusinessMetricsAdvice {
    private final ServiceRequestRepo requests;
    private final PageViewRepo views;

    public BusinessMetricsAdvice(ServiceRequestRepo requests, PageViewRepo views) {
        this.requests = requests;
        this.views = views;
    }

    @ModelAttribute("business")
    public AnalyticsService.Summary business(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        ZoneId cairo = ZoneId.of("Africa/Cairo");
        LocalDate today = LocalDate.now(cairo);
        LocalDate start = from == null ? today.withDayOfMonth(1) : from;
        LocalDate end = to == null ? today : to;
        var start0 = start.atStartOfDay(cairo).toInstant();
        var end0 = end.plusDays(1).atStartOfDay(cairo).toInstant();
        var inRange = views.findByViewedAtGreaterThanEqualOrderByViewedAtDesc(start0).stream()
                .filter(view -> view.getViewedAt().isBefore(end0))
                .toList();
        return AnalyticsService.summarize(requests.findAll(), inRange, start, end);
    }
}
