package com.fix.fixnow.service;

import com.fix.fixnow.model.Technician;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

@Service
public class TechnicianService {

    private final TechnicianRepo technicianRepo;
    private final ServiceRequestRepo serviceRequestRepo;
    private final TechnicianMatchingService technicianMatchingService;

    public TechnicianService(
            TechnicianRepo technicianRepo,
            ServiceRequestRepo serviceRequestRepo,
            TechnicianMatchingService technicianMatchingService
    ) {
        this.technicianRepo = technicianRepo;
        this.serviceRequestRepo = serviceRequestRepo;
        this.technicianMatchingService = technicianMatchingService;
    }

    public List<ServiceRequest> getAvailableRequests() {
        return serviceRequestRepo.findByStatusAndTechnicianIsNull(ServiceRequest.PENDING).stream()
                .filter(job -> !job.getUser().isSuspended()).toList();
    }

    public List<ServiceRequest> getAvailableRequestsForTechnician(Long technicianId) {
        Technician technician = technicianRepo.findById(technicianId)
                .orElseThrow(() -> new RuntimeException("Technician profile not found"));

        if (!technician.isAvailable() || technician.getUser().isSuspended()) {
            return List.of();
        }

        return getAvailableRequests().stream()
                .filter(request -> technicianMatchingService.matchesCategory(technician, request.getCategory()))
                .toList();
    }

    public List<ServiceRequest> getAssignedRequests(Long technicianId) {
        return serviceRequestRepo.findByTechnician_Id(technicianId);
    }

    @Transactional
    public ServiceRequest acceptRequest(Long requestId, Long technicianId) {
        ServiceRequest request = serviceRequestRepo.findById(requestId)
                .orElseThrow(() -> new RuntimeException("Sorry your order is currently unavailable, please wait"));

        Technician technician = technicianRepo.findById(technicianId)
                .orElseThrow(() -> new RuntimeException("Technicians are currently busy"));

        if (request.getUser().isSuspended() || technician.getUser().isSuspended())
            throw new IllegalStateException("Account suspended");
        if (ServiceRequest.ASSIGNED.equals(request.getStatus())) {
            if (request.getTechnician() == null ||
                    !request.getTechnician().getId().equals(technicianId)) {
                throw new RuntimeException("This request is not assigned to you");
            }
            request.setStatus(ServiceRequest.ACCEPTED);
            return serviceRequestRepo.save(request);
        }

        if (!ServiceRequest.PENDING.equals(request.getStatus())) {
            throw new RuntimeException("Only PENDING or assigned requests can be accepted");
        }

        if (request.getTechnician() != null) {
            throw new RuntimeException("This request is already taken");
        }

        if (!technician.isAvailable()) {
            throw new RuntimeException("Technician is not available");
        }

        if (!technicianMatchingService.matchesCategory(technician, request.getCategory())) {
            throw new RuntimeException("Technician skill does not match this request category");
        }

        request.setTechnician(technician);
        technician.setAvailable(false);
        request.setStatus(ServiceRequest.ACCEPTED);
        return serviceRequestRepo.save(request);
    }

    @Transactional
    public ServiceRequest completeRequest(Long requestId, Long technicianId) {
        ServiceRequest request = serviceRequestRepo.findById(requestId)
                .orElseThrow(() -> new RuntimeException("Sorry your order is currently unavailable, please wait"));

        if (!request.getStatus().equals(ServiceRequest.ACCEPTED)) {
            throw new RuntimeException("Only ACCEPTED requests can be completed");
        }

        if (request.getTechnician() == null ||
                !request.getTechnician().getId().equals(technicianId)) {
            throw new RuntimeException("This request is not assigned to you");
        }

        request.getTechnician().setAvailable(true);
        request.complete();
        // Older demo bookings could be paid in full before the job started.
        if (request.getDemoReceipt() != null && "PAID".equals(request.getPaymentStatus())) {
            request.settleDemoPayout(0);
        }
        return serviceRequestRepo.save(request);
    }

    public Optional<Technician> getTechnicianProfile(Long technicianId) {
        return technicianRepo.findById(technicianId);
    }

    @Transactional
    public Technician updateAvailability(Long technicianId, boolean available) {
        Technician technician = technicianRepo.findById(technicianId)
                .orElseThrow(() -> new RuntimeException("Technician profile not found"));

        if (available && hasActiveAssignedJobs(technicianId)) {
            throw new RuntimeException("Complete active jobs before becoming available");
        }

        technician.setAvailable(available);
        return technicianRepo.save(technician);
    }

    public boolean hasActiveAssignedJobs(Long technicianId) {
        return serviceRequestRepo.findByTechnician_Id(technicianId).stream()
                .anyMatch(request -> ServiceRequest.ASSIGNED.equals(request.getStatus()) ||
                        ServiceRequest.ACCEPTED.equals(request.getStatus()));
    }

    @Transactional
    public boolean acknowledgeWarning(Long requestId, Long technicianId) {
        ServiceRequest job = serviceRequestRepo.findLockedById(requestId).orElse(null);
        if (job == null || job.getWarning() == null || job.getTechnician() == null
                || !job.getTechnician().getId().equals(technicianId)) return false;
        job.getWarning().acknowledge();
        return true;
    }

    public BigDecimal getTotalEarnings(Long technicianId) {
        return serviceRequestRepo.findByTechnician_Id(technicianId).stream()
                .filter(request -> ServiceRequest.COMPLETED.equals(request.getStatus()))
                .filter(request -> "PAID".equals(request.getPaymentStatus()))
                .filter(request -> request.getFinalTransfer() != null)
                .map(ServiceRequest::getTechnicianNet)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
