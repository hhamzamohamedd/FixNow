package com.fix.fixnow.service;

import com.fix.fixnow.model.PageView;
import com.fix.fixnow.model.ServiceRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Business figures for one date range. */
public final class AnalyticsService {
    private AnalyticsService() {}

    public record Summary(long visitors, long orders, double conversionRate,
                          BigDecimal averageOrderValue, long repeatCustomers) {}

    /** The day the first payment arrived: the deposit, or the single payment of older bookings. */
    static LocalDate firstPaid(ServiceRequest job) {
        return job.getDepositDate() != null ? job.getDepositDate() : job.getPaidDate();
    }

    public static Summary summarize(List<ServiceRequest> requests, List<PageView> views,
                                    LocalDate from, LocalDate to) {
        List<ServiceRequest> orders = requests.stream()
                .filter(job -> within(firstPaid(job), from, to))
                .toList();
        long visitors = views.stream()
                .filter(view -> !view.getPath().startsWith("/technician"))
                .map(PageView::getVisitorId).distinct().count();
        double conversion = visitors == 0 ? 0 : Math.round(orders.size() * 1000.0 / visitors) / 10.0;

        BigDecimal total = orders.stream().map(ServiceRequest::getPriceEgp)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal average = orders.isEmpty() ? BigDecimal.ZERO
                : total.divide(BigDecimal.valueOf(orders.size()), 2, RoundingMode.HALF_UP);

        // Customers who ordered in the range and had paid for 2 or more orders by its end.
        Map<Long, Long> paidByCustomer = requests.stream()
                .filter(job -> job.getUser() != null && firstPaid(job) != null && !firstPaid(job).isAfter(to))
                .collect(Collectors.groupingBy(job -> job.getUser().getId(), Collectors.counting()));
        long repeat = orders.stream()
                .filter(job -> job.getUser() != null)
                .map(job -> job.getUser().getId()).distinct()
                .filter(id -> paidByCustomer.getOrDefault(id, 0L) >= 2)
                .count();

        return new Summary(visitors, orders.size(), conversion, average, repeat);
    }

    private static boolean within(LocalDate date, LocalDate from, LocalDate to) {
        return date != null && !date.isBefore(from) && !date.isAfter(to);
    }
}
