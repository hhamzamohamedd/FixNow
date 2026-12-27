package com.fix.fixnow.service;

import com.fix.fixnow.exception.BadRequestException;
import com.fix.fixnow.model.Review;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CustomerService {

    private final ServiceRequestRepo serviceRequestRepo;
    private final ReviewRepo reviewRepo;
    private final TechnicianRepo technicianRepo;
    private final PricingService pricingService;

    public CustomerService(
            ServiceRequestRepo serviceRequestRepo,
            ReviewRepo reviewRepo,
            TechnicianRepo technicianRepo,
            PricingService pricingService
    ) {
        this.serviceRequestRepo = serviceRequestRepo;
        this.reviewRepo = reviewRepo;
        this.technicianRepo = technicianRepo;
        this.pricingService = pricingService;
    }

    @org.springframework.beans.factory.annotation.Value("${fixnow.commission-percent:25}")
    private int commissionPercent;

    @Transactional
    public ServiceRequest createRequest(ServiceRequest request) {
        request.beginBooking(commissionPercent);
        request.setPriceEgp(request.getSelectedServiceBasePrice() == null
                ? pricingService.quote(request.getCategory(), request.getUrgency())
                : pricingService.quote(request.getSelectedServiceBasePrice(), request.getUrgency()));
        request.setPaymentStatus("UNPAID");
        return serviceRequestRepo.save(request);
    }

    @Transactional
    public boolean clearDeclinedCheckout(Long id, Long userId, String order, String cents) {
        ServiceRequest job = serviceRequestRepo.findLockedById(id).orElse(null);
        if (job == null || !job.isPayable() || !userId.equals(job.getUser().getId())
                || !order.equals(job.getPaymobOrderId())
                || !job.getDue().movePointRight(2).toPlainString().equals(cents)) return false;
        job.clearCheckout();
        job.getUser().cancelCardSave(order);
        return true;
    }

    @Transactional
    public boolean confirmPayment(String order, String amountCents) {
        ServiceRequest request = serviceRequestRepo.findByPaymobOrderId(order).orElse(null);
        if (request == null) return serviceRequestRepo.findByDepositOrderId(order).isPresent();
        if ("PAID".equals(request.getPaymentStatus())) return true;
        if (!request.isPayable() || !request.getDue().movePointRight(2).toPlainString().equals(amountCents))
            return false;
        request.recordPayment(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo")));
        return true;
    }

    public List<ServiceRequest> getMyRequests(Long customerId) {
        return serviceRequestRepo.findByUser_Id(customerId);
    }

    @Transactional
    public Review addReview(Review review) {
        if (review.getRequest() == null || review.getRequest().getId() == null) {
            throw new BadRequestException("Review must be linked to a request");
        }

        ServiceRequest request = serviceRequestRepo.findLockedById(review.getRequest().getId())
                .orElseThrow(() -> new BadRequestException("Request not found"));

        if (request.getUser() == null || review.getUser() == null ||
                !request.getUser().getId().equals(review.getUser().getId())) {
            throw new BadRequestException("Review does not belong to this customer");
        }

        if (request.getTechnician() == null) {
            throw new BadRequestException("Request does not have an assigned technician");
        }

        if (!ServiceRequest.COMPLETED.equals(request.getStatus())) {
            throw new BadRequestException("Request must be completed before adding a review");
        }

        if (reviewRepo.existsByRequest_Id(request.getId())) {
            throw new BadRequestException("You already reviewed this request");
        }

        Technician fullTech = technicianRepo.findById(request.getTechnician().getId())
                .orElseThrow(() -> new RuntimeException("Technician not found"));

        review.setRequest(request);
        review.setTechnician(fullTech);
        Review savedReview = reviewRepo.save(review);
        request.setCheckoutRating(savedReview.getRating());
        if (savedReview.getRating() > 3) request.autoTransferPayout();
        serviceRequestRepo.save(request);

        List<Review> reviews = reviewRepo.findByTechnician_Id(fullTech.getId());
        double avg = reviews.stream().mapToInt(Review::getRating).average().orElse(savedReview.getRating());
        fullTech.setRating(avg);
        technicianRepo.save(fullTech);

        return savedReview;
    }
}
