package com.fix.fixnow.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Entity
@Table(name = "service_requests")
public class ServiceRequest extends PhotoOwner {
    @Transient private BigDecimal selectedServiceBasePrice;
    public BigDecimal getSelectedServiceBasePrice() { return selectedServiceBasePrice; }
    public void setSelectedServiceBasePrice(BigDecimal price) { selectedServiceBasePrice = price; }
    private Boolean chatBlocked;

    public boolean isChatBlocked() { return Boolean.TRUE.equals(chatBlocked); }
    public void setChatBlocked(boolean blocked) { chatBlocked = blocked; }

    public boolean isChatPaused() {
        return isChatBlocked() || getUser().isSuspended() || (technician != null
                && technician.getUser() != null && technician.getUser().isSuspended());
    }

    public static final String PENDING = "PENDING";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String ASSIGNED = "ASSIGNED";
    public static final String COMPLETED = "COMPLETED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 255)
    private String description;

    // NOTE: Migrate to an enum after services/repositories/templates stop depending on String status values.
    @NotBlank
    @Pattern(regexp = "PAYMENT_DUE|DEPOSIT_DUE|PENDING|ACCEPTED|ASSIGNED|COMPLETED|CANCELLED")
    private String status;

    @NotBlank
    @Size(max = 255)
    private String category;

    @NotBlank
    @Size(max = 255)
    private String location;

    @NotBlank
    @Size(max = 255)
    private String urgency;

    @Column(precision = 10, scale = 2)
    private BigDecimal priceEgp;

    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("'UNPAID'")
    private String paymentStatus = "UNPAID";

    private String paymobOrderId;
    private String depositOrderId;
    private java.time.Instant checkoutExpiry;
    private Long offerDeadline;

    public Long getOfferDeadline() { return offerDeadline; }
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(length = 4096)
    private String checkoutUrl;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String activeCheckout() {
        return checkoutExpiry != null && checkoutExpiry.isAfter(java.time.Instant.now()) ? checkoutUrl : null;
    }
    public boolean checkoutExpired() {
        return checkoutExpiry != null && activeCheckout() == null;
    }

    public void clearCheckout() {
        checkoutUrl = null;
        checkoutExpiry = null;
    }

    public void rememberCheckout(String url) {
        checkoutUrl = url;
        checkoutExpiry = java.time.Instant.now().plusSeconds(3600);
    }
    private java.time.LocalDate depositDate;
    private java.time.LocalDate paidDate;
    private java.time.LocalDate completedDate;
    private Integer commissionPercent;

    public boolean isPaymentHeld() {
        return "DEPOSIT_PAID".equals(paymentStatus)
                || ("PAID".equals(paymentStatus) && !COMPLETED.equals(status));
    }

    public BigDecimal getHeldAmount() {
        if (isPayoutOnHold()) return getTransferDue();
        if (!isPaymentHeld() || priceEgp == null) return BigDecimal.ZERO;
        return "DEPOSIT_PAID".equals(paymentStatus) ? getDeposit() : priceEgp;
    }

    public BigDecimal getRefundAmount() {
        if (!"REFUND_PENDING".equals(paymentStatus) || priceEgp == null) return BigDecimal.ZERO;
        return paidDate != null ? priceEgp : getDeposit();
    }

    public String getPaymentLabel() {
        if ("REFUND_PENDING".equals(paymentStatus)) return "Refund in process · " + getRefundAmount() + " EGP";
        if ("DEPOSIT_PAID".equals(paymentStatus)) return "Deposit paid · " + getBalance() + " EGP remaining";
        if (isPaymentHeld()) return "Paid in full · held until completion";
        return paymentStatus;
    }

    public java.time.LocalDate getEarnedDate() {
        if (!COMPLETED.equals(status) || !"PAID".equals(paymentStatus) || paidDate == null) return null;
        return completedDate != null && completedDate.isAfter(paidDate) ? completedDate : paidDate;
    }

    public void complete() {
        if (!ACCEPTED.equals(status)) throw new IllegalStateException("Job must be accepted first");
        completedDate = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo"));
        status = COMPLETED;
    }
    private String depositTransfer;
    private String finalTransfer;

    // Snapshot the decision at checkout so later review moderation cannot change a payout.
    private Integer checkoutRating;
    @Column(precision = 10, scale = 2)
    private BigDecimal payoutDeductionAmount;
    @Size(max = 500)
    private String payoutDeductionReason;
    private boolean payoutApproved;

    @Embedded
    private JobWarning warning;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public JobWarning getWarning() { return warning; }

    public boolean issueWarning(String message, Integer rating) {
        if (warning != null || technician == null || !COMPLETED.equals(status)
                || rating == null || rating < 1 || rating > 3
                || message.isBlank() || message.length() > 500) return false;
        warning = new JobWarning(message, rating);
        return true;
    }

    public Integer getCheckoutRating() { return checkoutRating; }
    public void setCheckoutRating(Integer checkoutRating) { this.checkoutRating = checkoutRating; }

    public BigDecimal getPayoutDeductionAmount() { return payoutDeductionAmount == null ? BigDecimal.ZERO : payoutDeductionAmount; }
    public String getPayoutDeductionReason() { return payoutDeductionReason; }
    public boolean isPayoutApproved() { return payoutApproved; }

    public boolean isPayoutOnHold() {
        return checkoutRating != null && checkoutRating >= 1 && checkoutRating <= 3
                && !payoutApproved && finalTransfer == null && getTransferDue().signum() > 0;
    }

    public String getDepositTransfer() { return depositTransfer; }
    public String getFinalTransfer() { return finalTransfer; }

    public BigDecimal getTransferDue() {
        // Keep an automatic payout visible until an external/manual reference
        // replaces it, so the admin can reconcile the bank transfer if needed.
        if (technician == null || (finalTransfer != null && !finalTransfer.startsWith("AUTO-PAYOUT-"))
                || getEarnedDate() == null) return BigDecimal.ZERO;
        BigDecimal due = depositTransfer == null ? getTechnicianNet() : getTechnicianNet().subtract(depositNet());
        if (payoutApproved && getPayoutDeductionAmount().signum() > 0) {
            due = due.subtract(getPayoutDeductionAmount()).setScale(2, java.math.RoundingMode.HALF_UP);
        }
        return due.max(BigDecimal.ZERO);
    }

    public boolean approvePayout(BigDecimal deductionAmount, String reason, String reference) {
        BigDecimal available = getTransferDue();
        if (finalTransfer != null || getTransferDue().signum() <= 0
                || deductionAmount == null || deductionAmount.signum() < 0
                || deductionAmount.scale() > 2 || deductionAmount.compareTo(available) > 0
                || reference == null || reference.isBlank() || reference.length() > 100
                || (deductionAmount.signum() > 0 && (reason == null || reason.isBlank() || reason.length() > 500))) return false;
        payoutDeductionAmount = deductionAmount.setScale(2, java.math.RoundingMode.HALF_UP);
        payoutDeductionReason = reason == null ? "" : reason.strip();
        payoutApproved = true;
        finalTransfer = reference.strip();
        return true;
    }

    public boolean autoTransferPayout() {
        return checkoutRating != null && checkoutRating > 3 && finalTransfer == null
                && getTransferDue().signum() > 0 && approvePayout(BigDecimal.ZERO, "", "AUTO-PAYOUT-" + id);
    }

    private BigDecimal depositNet() {
        return getDeposit().subtract(getDeposit().multiply(BigDecimal.valueOf(getCommissionPercent()))
                .movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_UP));
    }

    public static final String PAYMENT_DUE = "PAYMENT_DUE";
    public static final String DEPOSIT_DUE = "DEPOSIT_DUE";
    public java.time.LocalDate getDepositDate() { return depositDate; }
    public java.time.LocalDate getPaidDate() { return paidDate; }
    public String getDepositOrderId() { return depositOrderId; }
    public int getCommissionPercent() { return commissionPercent == null ? 0 : commissionPercent; }

    public void beginBooking(int percent) {
        if (percent < 0 || percent > 100) throw new IllegalArgumentException("Invalid commission");
        commissionPercent = percent;
        status = DEPOSIT_DUE;
    }

    public boolean isQuoteEditable() {
        return (PAYMENT_DUE.equals(status) || DEPOSIT_DUE.equals(status)) && paymobOrderId == null && depositDate == null;
    }

    public boolean isPayable() {
        return priceEgp != null && priceEgp.signum() > 0 && !"PAID".equals(paymentStatus)
                && (PAYMENT_DUE.equals(status) || DEPOSIT_DUE.equals(status) || COMPLETED.equals(status));
    }

    public BigDecimal getDeposit() {
        if (priceEgp == null) return BigDecimal.ZERO;
        return priceEgp.divide(BigDecimal.valueOf(2), 2, java.math.RoundingMode.HALF_UP);
    }

    public BigDecimal getBalance() {
        if (priceEgp == null) return BigDecimal.ZERO;
        return depositDate == null ? priceEgp : priceEgp.subtract(getDeposit());
    }

    public BigDecimal getDue() {
        if (!isPayable()) return BigDecimal.ZERO;
        return DEPOSIT_DUE.equals(status) ? getDeposit() : getBalance();
    }

    public BigDecimal getCommission() {
        if (priceEgp == null) return BigDecimal.ZERO;
        return priceEgp.multiply(BigDecimal.valueOf(getCommissionPercent())).movePointLeft(2)
                .setScale(2, java.math.RoundingMode.HALF_UP);
    }

    public BigDecimal getTechnicianNet() { return priceEgp == null ? BigDecimal.ZERO : priceEgp.subtract(getCommission()); }

    public void recordPayment(java.time.LocalDate date) {
        clearCheckout();
        if (!isPayable()) throw new IllegalStateException("No payment due");
        if (DEPOSIT_DUE.equals(status)) {
            depositDate = date;
            depositOrderId = paymobOrderId;
            paymobOrderId = null;
            paymentStatus = "DEPOSIT_PAID";
            status = PENDING;
        } else {
            paidDate = date;
            paymentStatus = "PAID";
            if (PAYMENT_DUE.equals(status)) status = PENDING;
        }
        if (PENDING.equals(status)) offerDeadline = System.currentTimeMillis() + 30_000L;
    }

    @NotNull
    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne
    @JoinColumn(name = "technician_id")
    private Technician technician;

    public ServiceRequest() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public String getUrgency() { return urgency; }
    public void setUrgency(String urgency) { this.urgency = urgency; }

    public boolean canBeCancelled() {
        return !ACCEPTED.equals(status) && !COMPLETED.equals(status) && !CANCELLED.equals(status);
    }

    public void cancel() {
        if (!canBeCancelled()) throw new IllegalStateException("This request can no longer be cancelled");
        clearCheckout();
        status = CANCELLED;
        paymentStatus = depositDate != null || paidDate != null ? "REFUND_PENDING" : "CANCELLED";
        technician = null;
        offerDeadline = null;
    }

    public BigDecimal getPriceEgp() { return priceEgp; }
    public void setPriceEgp(BigDecimal priceEgp) { this.priceEgp = priceEgp; }

    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }

    public String getPaymobOrderId() { return paymobOrderId; }
    public void setPaymobOrderId(String paymobOrderId) { this.paymobOrderId = paymobOrderId; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public Technician getTechnician() { return technician; }
    public void setTechnician(Technician technician) { this.technician = technician; }
}
