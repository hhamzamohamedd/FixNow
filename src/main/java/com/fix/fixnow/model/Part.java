package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.math.BigDecimal;

/** SCM: a spare part kept in stock. */
@Entity
@Table(name = "scm_parts")
public class Part {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, length = 120) private String name;
    private Long supplierId;
    @Column(precision = 10, scale = 2, nullable = false) private BigDecimal unitCost;
    private int stock;
    private int reorderLevel;

    public Part() {}
    public Part(String name, Long supplierId, BigDecimal unitCost, int reorderLevel) {
        this.name = name;
        this.supplierId = supplierId;
        this.unitCost = unitCost;
        this.reorderLevel = reorderLevel;
    }
    public Long getId() { return id; }
    public String getName() { return name; }
    public Long getSupplierId() { return supplierId; }
    public BigDecimal getUnitCost() { return unitCost; }
    public int getStock() { return stock; }
    public int getReorderLevel() { return reorderLevel; }
    public boolean isLowStock() { return stock <= reorderLevel; }
    public BigDecimal getStockValue() { return unitCost.multiply(BigDecimal.valueOf(stock)); }

    public void receive(int quantity, BigDecimal newCost) {
        stock += quantity;
        unitCost = newCost;
    }

    public void consume(int quantity) {
        if (quantity > stock) throw new IllegalArgumentException("Not enough stock. Only " + stock + " left.");
        stock -= quantity;
    }
}
