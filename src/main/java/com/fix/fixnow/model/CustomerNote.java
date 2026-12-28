package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.time.LocalDate;

/** CRM: a note about a customer, with an optional follow-up date. */
@Entity
@Table(name = "crm_notes")
public class CustomerNote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private Long customerId;
    @Column(nullable = false, length = 500) private String note;
    private LocalDate createdOn;
    private LocalDate followUpOn;
    private boolean done;

    public CustomerNote() {}
    public CustomerNote(Long customerId, String note, LocalDate createdOn, LocalDate followUpOn) {
        this.customerId = customerId;
        this.note = note;
        this.createdOn = createdOn;
        this.followUpOn = followUpOn;
    }
    public Long getId() { return id; }
    public Long getCustomerId() { return customerId; }
    public String getNote() { return note; }
    public LocalDate getCreatedOn() { return createdOn; }
    public LocalDate getFollowUpOn() { return followUpOn; }
    public boolean isDone() { return done; }
    public void markDone() { done = true; }
}
