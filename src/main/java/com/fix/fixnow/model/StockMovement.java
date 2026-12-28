package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** SCM: history of stock bought (IN) and used on jobs (OUT). */
@Entity
@Table(name = "scm_movements")
public class StockMovement {
    public static final String IN = "IN";
    public static final String OUT = "OUT";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private Long partId;
    @Column(length = 120) private String partName;
    @Column(length = 3) private String kind;
    private int quantity;
    @Column(precision = 10, scale = 2) private BigDecimal unitCost;
    private Long requestId;
    private LocalDate movedOn;

    public StockMovement() {}
    public StockMovement(Part part, String kind, int quantity, Long requestId, LocalDate movedOn) {
        this.partId = part.getId();
        this.partName = part.getName();
        this.kind = kind;
        this.quantity = quantity;
        this.unitCost = part.getUnitCost();
        this.requestId = requestId;
        this.movedOn = movedOn;
    }
    public Long getId() { return id; }
    public Long getPartId() { return partId; }
    public String getPartName() { return partName; }
    public String getKind() { return kind; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public Long getRequestId() { return requestId; }
    public LocalDate getMovedOn() { return movedOn; }
    public BigDecimal getTotal() { return unitCost.multiply(BigDecimal.valueOf(quantity)); }
}
