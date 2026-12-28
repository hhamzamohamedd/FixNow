package com.fix.fixnow.model;

import jakarta.persistence.*;

/** SCM: a company we buy spare parts from. */
@Entity
@Table(name = "scm_suppliers")
public class Supplier {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, length = 120) private String name;
    @Column(length = 30) private String phone;

    public Supplier() {}
    public Supplier(String name, String phone) { this.name = name; this.phone = phone; }
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
}
