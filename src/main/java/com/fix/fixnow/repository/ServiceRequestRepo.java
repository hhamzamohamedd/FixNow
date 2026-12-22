package com.fix.fixnow.repository;

import com.fix.fixnow.model.ServiceRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ServiceRequestRepo extends JpaRepository<ServiceRequest, Long> {
    @org.springframework.data.jpa.repository.Query("select r.paymobOrderId from ServiceRequest r where r.id = ?1 and r.user.id = ?2 and r.paymentStatus <> 'PAID'")
    Optional<String> outstandingOrder(Long requestId, Long customerId);

    @org.springframework.data.jpa.repository.Query("""
            select r.id from ServiceRequest r
            where r.user.id = ?1 and r.paymobOrderId = ?2
              and r.status = 'COMPLETED' and r.paymentStatus = 'PAID' and r.technician is not null
              and not exists (select v.id from Review v where v.request = r)
            """)
    Optional<Long> reviewablePayment(Long customerId, String order);

    List<ServiceRequest> findByUser_Id(Long userId);
    @org.springframework.data.jpa.repository.Query("select r.id from ServiceRequest r where r.user.id = ?1 and r.status in ('ACCEPTED','COMPLETED')")
    List<Long> acceptedRequestIds(Long customerId);
    List<ServiceRequest> findByStatus(String status);
    List<ServiceRequest> findByStatusAndTechnicianIsNull(String status);
    List<ServiceRequest> findByTechnician_Id(Long technicianId);
    Optional<ServiceRequest> findByUser_IdAndTechnician_Id(Long userId, Long technicianId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<ServiceRequest> findLockedById(Long id);
    Optional<ServiceRequest> findByDepositOrderId(String id);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<ServiceRequest> findByPaymobOrderId(String paymobOrderId);
    Optional<ServiceRequest> findFirstByUser_IdAndStatusAndPaymentStatusNot(Long userId, String status, String paymentStatus);
}
