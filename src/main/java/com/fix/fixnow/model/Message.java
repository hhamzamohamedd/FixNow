package com.fix.fixnow.model;

import jakarta.persistence.*;

@Entity
@Table(name = "messages")
public class Message extends PhotoOwner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 500)
    private String content;

    private Long timestamp;

    // Existing messages have NULL and should not generate retroactive alerts.
    private Boolean unread = true;

    @ManyToOne
    @JoinColumn(name = "sender_id")
    private User sender;

    @ManyToOne
    @JoinColumn(name = "receiver_id")
    private User receiver;

    @ManyToOne
    @JoinColumn(name = "request_id")
    private ServiceRequest request;

    public Message() {}

    public Long getId() {
        return id;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Long getTimestamp() {
        return timestamp;
    }

    public java.time.LocalDateTime getSentAt() {
        return timestamp == null ? null : java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(timestamp), java.time.ZoneId.of("Africa/Cairo"));
    }

    public void setTimestamp(Long timestamp) {
        this.timestamp = timestamp;
    }

    public User getSender() {
        return sender;
    }

    public void setSender(User sender) {
        this.sender = sender;
    }

    public User getReceiver() {
        return receiver;
    }

    public void setReceiver(User receiver) {
        this.receiver = receiver;
    }

    public ServiceRequest getRequest() {
        return request;
    }

    public void setRequest(ServiceRequest request) {
        this.request = request;
    }
}
