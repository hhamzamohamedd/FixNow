package com.fix.fixnow.service;

import com.fix.fixnow.model.ServiceRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Unsaved bookings used only as input to the admin report. */
public final class EarningsPreview {
    private static final int[] PRICES = {500, 450, 600, 350, 550, 750, 625};

    private EarningsPreview() {}

    public static List<ServiceRequest> bookings(LocalDate today) {
        List<ServiceRequest> jobs = new ArrayList<>();
        LocalDate first = today.withDayOfYear(1).minusYears(1);
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            int index = day.getDayOfYear();
            int count = 2 + (index * 3 % 5);
            for (int i = 0; i < count; i++) {
                ServiceRequest job = deposit(day, PRICES[(index + i) % PRICES.length]);
                job.setStatus(ServiceRequest.COMPLETED);
                job.recordPayment(day);
                jobs.add(job);
            }
        }
        // These jobs have received only the initial 50%.
        jobs.add(deposit(today, 500));
        jobs.add(deposit(today, 600));
        jobs.add(deposit(today, 450));
        return jobs;
    }

    private static ServiceRequest deposit(LocalDate day, int price) {
        var job = new ServiceRequest();
        job.beginBooking(25);
        job.setPriceEgp(BigDecimal.valueOf(price).setScale(2));
        job.recordPayment(day);
        return job;
    }
}
