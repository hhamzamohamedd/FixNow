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

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 255)
    private String description;

    // TODO: Migrate to an enum after services/repositories/templates stop depending on String status values.
    @NotBlank
    @Pattern(regexp = "PAYMENT_DUE|DEPOSIT_DUE|PENDING|ACCEPTED|ASSIGNED|COMPLETED")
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
    private String demoReceipt;
    private String demoDepositReceipt;
    @Enumerated(EnumType.STRING)
    private DemoCard demoDepositCard;

    public String getDemoDepositReceipt() { return demoDepositReceipt; }
    public DemoCard getDemoDepositCard() { return demoDepositCard; }
    private BigDecimal demoAmount;
    @Enumerated(EnumType.STRING)
    private DemoCard demoPaymentCard;

    public String getDemoReceipt() { return demoReceipt; }
    public BigDecimal getDemoAmount() { return demoAmount; }
    public DemoCard getDemoPaymentCard() { return demoPaymentCard; }

    public void recordDemoPayment(DemoCard card) {
        demoAmount = getDue();
        demoPaymentCard = card;
        demoReceipt = "DEMO-" + id + "-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        if (DEPOSIT_DUE.equals(status)) {
            demoDepositReceipt = demoReceipt;
            demoDepositCard = card;
        }
        getUser().cancelCardSave(paymobOrderId);
        paymobOrderId = null;
        recordPayment(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo")));
    }
    private String depositOrderId;
    private java.time.Instant checkoutExpiry;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(length = 4096)
    private String checkoutUrl;

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String activeCheckout() {
        return checkoutExpiry != null && checkoutExpiry.isAfter(java.time.Instant.now()) ? checkoutUrl : null;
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
        if (!isPaymentHeld()) return BigDecimal.ZERO;
        return "DEPOSIT_PAID".equals(paymentStatus) ? getDeposit() : priceEgp;
    }

    public String getPaymentLabel() {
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

    public boolean isPayoutOnHold() {
        return checkoutRating != null && checkoutRating >= 1 && checkoutRating <= 3
                && finalTransfer == null && getTransferDue().signum() > 0;
    }

    public void settleDemoPayout(int rating) {
        if (demoReceipt == null || getEarnedDate() == null || technician == null
                || rating < 0 || rating > 5 || checkoutRating != null || finalTransfer != null)
            throw new IllegalStateException("Invalid demo payout");
        checkoutRating = rating;
        if (rating == 0 || rating >= 4) finalTransfer = "AUTO-" + demoReceipt;
    }

    public boolean approveDemoPayout() {
        if (!isPayoutOnHold()) return false;
        finalTransfer = "APPROVED-" + demoReceipt;
        return true;
    }

    public String getDepositTransfer() { return depositTransfer; }
    public String getFinalTransfer() { return finalTransfer; }

    public BigDecimal getTransferDue() {
        if (technician == null || finalTransfer != null || getEarnedDate() == null) return BigDecimal.ZERO;
        return depositTransfer == null ? getTechnicianNet() : getTechnicianNet().subtract(depositNet());
    }

    private BigDecimal depositNet() {
        return getDeposit().subtract(getDeposit().multiply(BigDecimal.valueOf(getCommissionPercent()))
                .movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_UP));
    }

    public boolean recordTransfer(BigDecimal amount, String reference, boolean finalPayment) {
        if (checkoutRating != null || reference.isBlank() || reference.length() > 100 || amount.signum() <= 0
                || !finalPayment || amount.compareTo(getTransferDue()) != 0
                || reference.equals(depositTransfer)) return false;
        finalTransfer = reference;
        return true;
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
