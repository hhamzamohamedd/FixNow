package com.fix.fixnow.service;

import com.fix.fixnow.model.CustomerNote;
import com.fix.fixnow.model.Part;
import com.fix.fixnow.model.Review;
import com.fix.fixnow.model.Role;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.StockMovement;
import com.fix.fixnow.model.Supplier;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.CustomerNoteRepo;
import com.fix.fixnow.repository.PartRepo;
import com.fix.fixnow.repository.ReviewRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.StockMovementRepo;
import com.fix.fixnow.repository.SupplierRepo;
import com.fix.fixnow.repository.TechnicianRepo;
import com.fix.fixnow.repository.UserRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Business logic for the CRM, ERP and SCM admin modules. */
@Service
public class BusinessSuiteService {

    public record CustomerRow(Long id, String name, String email, String phone, long orders,
                              BigDecimal spent, LocalDate lastOrder, String rating, String segment) {}

    public record TechnicianRow(String name, String skill, long completedJobs,
                                BigDecimal earned, double rating, boolean available) {}

    public record ErpReport(BigDecimal collected, BigDecimal commission, BigDecimal technicianNet,
                            BigDecimal purchases, BigDecimal partsUsed, BigDecimal result,
                            BigDecimal payoutsDue, BigDecimal held, BigDecimal stockValue,
                            long lowStock, List<TechnicianRow> technicians) {}

    private final UserRepo users;
    private final ServiceRequestRepo requests;
    private final ReviewRepo reviews;
    private final TechnicianRepo technicians;
    private final CustomerNoteRepo notes;
    private final SupplierRepo suppliers;
    private final PartRepo parts;
    private final StockMovementRepo movements;

    public BusinessSuiteService(UserRepo users, ServiceRequestRepo requests, ReviewRepo reviews,
                                TechnicianRepo technicians, CustomerNoteRepo notes, SupplierRepo suppliers,
                                PartRepo parts, StockMovementRepo movements) {
        this.users = users;
        this.requests = requests;
        this.reviews = reviews;
        this.technicians = technicians;
        this.notes = notes;
        this.suppliers = suppliers;
        this.parts = parts;
        this.movements = movements;
    }

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("Africa/Cairo"));
    }

    // ---------------- CRM ----------------

    @Transactional(readOnly = true)
    public List<CustomerRow> customers() {
        List<ServiceRequest> allRequests = requests.findAll();
        List<Review> allReviews = reviews.findAll();
        List<CustomerRow> rows = new ArrayList<>();
        for (User user : users.findAll()) {
            if (user.getRole() != Role.CUSTOMER) continue;
            long orders = 0;
            BigDecimal spent = BigDecimal.ZERO;
            LocalDate last = null;
            for (ServiceRequest job : allRequests) {
                if (job.getUser() == null || !user.getId().equals(job.getUser().getId())) continue;
                if (ServiceRequest.CANCELLED.equals(job.getStatus())) continue;
                LocalDate paid = job.getDepositDate() != null ? job.getDepositDate() : job.getPaidDate();
                if (paid == null) continue;
                orders++;
                if (job.getDepositDate() != null) spent = spent.add(job.getDeposit());
                if (job.getPaidDate() != null) spent = spent.add(job.getBalance());
                if (last == null || paid.isAfter(last)) last = paid;
            }
            var average = allReviews.stream()
                    .filter(r -> r.getUser() != null && user.getId().equals(r.getUser().getId()))
                    .mapToInt(r -> r.getRating()).average();
            String rating = average.isPresent() ? String.valueOf(Math.round(average.getAsDouble() * 10) / 10.0) : "-";
            rows.add(new CustomerRow(user.getId(), user.getName(), user.getEmail(), user.getPhone(),
                    orders, spent, last, rating, segment(orders, last, today())));
        }
        rows.sort(Comparator.comparing(CustomerRow::spent).reversed());
        return rows;
    }

    static String segment(long orders, LocalDate lastOrder, LocalDate today) {
        if (orders == 0) return "Lead";
        if (lastOrder != null && lastOrder.isBefore(today.minusDays(90))) return "At risk";
        return orders >= 2 ? "Loyal" : "Active";
    }

    public List<CustomerNote> openNotes() {
        return notes.findAll().stream()
                .filter(n -> !n.isDone())
                .sorted(Comparator.comparing(CustomerNote::getFollowUpOn,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    @Transactional
    public void addNote(Long customerId, String text, LocalDate followUp) {
        User customer = users.findById(customerId).orElse(null);
        if (customer == null || customer.getRole() != Role.CUSTOMER) {
            throw new IllegalArgumentException("Customer not found.");
        }
        notes.save(new CustomerNote(customerId, required(text, 500, "Note"), today(), followUp));
    }

    @Transactional
    public void completeNote(Long id) {
        notes.findById(id).ifPresent(CustomerNote::markDone);
    }

    // ---------------- SCM ----------------

    public List<Supplier> suppliers() {
        return suppliers.findAll();
    }

    public List<Part> parts() {
        return parts.findAll().stream().sorted(Comparator.comparing(Part::getName)).toList();
    }

    public List<StockMovement> movements() {
        return movements.findAll().stream()
                .sorted(Comparator.comparing(StockMovement::getId).reversed())
                .limit(50)
                .toList();
    }

    /** Jobs that parts can be used on. */
    public List<ServiceRequest> activeJobs() {
        return requests.findAll().stream()
                .filter(r -> ServiceRequest.ACCEPTED.equals(r.getStatus())
                        || ServiceRequest.COMPLETED.equals(r.getStatus()))
                .sorted(Comparator.comparing(ServiceRequest::getId).reversed())
                .toList();
    }

    @Transactional
    public void addSupplier(String name, String phone) {
        String cleanPhone = phone == null ? "" : phone.strip();
        if (cleanPhone.length() > 30) throw new IllegalArgumentException("Phone is too long.");
        suppliers.save(new Supplier(required(name, 120, "Supplier name"), cleanPhone));
    }

    @Transactional
    public void addPart(String name, Long supplierId, BigDecimal unitCost, int reorderLevel) {
        checkCost(unitCost);
        if (reorderLevel < 0) throw new IllegalArgumentException("Reorder level cannot be negative.");
        if (supplierId != null && !suppliers.existsById(supplierId)) {
            throw new IllegalArgumentException("Supplier not found.");
        }
        parts.save(new Part(required(name, 120, "Part name"), supplierId, unitCost, reorderLevel));
    }

    @Transactional
    public void purchase(Long partId, int quantity, BigDecimal unitCost) {
        checkQuantity(quantity);
        checkCost(unitCost);
        Part part = part(partId);
        part.receive(quantity, unitCost);
        movements.save(new StockMovement(part, StockMovement.IN, quantity, null, today()));
    }

    @Transactional
    public void useOnJob(Long partId, int quantity, Long requestId) {
        checkQuantity(quantity);
        boolean validJob = activeJobs().stream().anyMatch(r -> r.getId().equals(requestId));
        if (!validJob) throw new IllegalArgumentException("Choose an accepted or completed job.");
        Part part = part(partId);
        part.consume(quantity);
        movements.save(new StockMovement(part, StockMovement.OUT, quantity, requestId, today()));
    }

    // ---------------- ERP ----------------

    @Transactional(readOnly = true)
    public ErpReport report(LocalDate from, LocalDate to) {
        BigDecimal collected = BigDecimal.ZERO;
        BigDecimal commission = BigDecimal.ZERO;
        BigDecimal technicianNet = BigDecimal.ZERO;
        BigDecimal payoutsDue = BigDecimal.ZERO;
        BigDecimal held = BigDecimal.ZERO;
        List<ServiceRequest> jobs = requests.findAll();
        for (ServiceRequest job : jobs) {
            if (within(job.getDepositDate(), from, to)) collected = collected.add(job.getDeposit());
            if (within(job.getPaidDate(), from, to)) collected = collected.add(job.getBalance());
            if (within(job.getEarnedDate(), from, to)) {
                commission = commission.add(job.getCommission());
                technicianNet = technicianNet.add(job.getTechnicianNet());
            }
            payoutsDue = payoutsDue.add(job.getTransferDue());
            held = held.add(job.getHeldAmount());
        }

        BigDecimal purchases = BigDecimal.ZERO;
        BigDecimal partsUsed = BigDecimal.ZERO;
        for (StockMovement movement : movements.findAll()) {
            if (!within(movement.getMovedOn(), from, to)) continue;
            if (StockMovement.IN.equals(movement.getKind())) purchases = purchases.add(movement.getTotal());
            else partsUsed = partsUsed.add(movement.getTotal());
        }

        BigDecimal stockValue = BigDecimal.ZERO;
        long lowStock = 0;
        for (Part part : parts.findAll()) {
            stockValue = stockValue.add(part.getStockValue());
            if (part.isLowStock()) lowStock++;
        }

        List<TechnicianRow> team = new ArrayList<>();
        for (Technician technician : technicians.findAll()) {
            long completed = 0;
            BigDecimal earned = BigDecimal.ZERO;
            for (ServiceRequest job : jobs) {
                if (job.getTechnician() == null || !technician.getId().equals(job.getTechnician().getId())) continue;
                if (within(job.getEarnedDate(), from, to)) {
                    completed++;
                    earned = earned.add(job.getTechnicianNet());
                }
            }
            team.add(new TechnicianRow(technician.getName(), technician.getSkill(), completed, earned,
                    Math.round(technician.getRating() * 10) / 10.0, technician.isAvailable()));
        }
        team.sort(Comparator.comparing(TechnicianRow::earned).reversed());

        return new ErpReport(collected, commission, technicianNet, purchases, partsUsed,
                commission.subtract(partsUsed), payoutsDue, held, stockValue, lowStock, team);
    }

    // ---------------- helpers ----------------

    private Part part(Long id) {
        return parts.findLockedById(id).orElseThrow(() -> new IllegalArgumentException("Part not found."));
    }

    private static boolean within(LocalDate date, LocalDate from, LocalDate to) {
        return date != null && !date.isBefore(from) && !date.isAfter(to);
    }

    private static String required(String value, int max, String label) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new IllegalArgumentException(label + " must be 1 to " + max + " characters.");
        }
        return clean;
    }

    private static void checkQuantity(int quantity) {
        if (quantity < 1 || quantity > 100000) {
            throw new IllegalArgumentException("Quantity must be between 1 and 100000.");
        }
    }

    private static void checkCost(BigDecimal cost) {
        if (cost == null || cost.signum() <= 0 || cost.scale() > 2
                || cost.compareTo(new BigDecimal("1000000")) > 0) {
            throw new IllegalArgumentException("Cost must be between 0.01 and 1,000,000 EGP.");
        }
    }
}
