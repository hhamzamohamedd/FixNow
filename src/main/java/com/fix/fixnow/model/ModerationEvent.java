package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Snapshot identifiers so deleting a job or account does not erase the audit trail. */
@Entity
@Table(name = "moderation_events")
public class ModerationEvent {
    public enum Action { BLOCK_CHAT, UNBLOCK_CHAT, SUSPEND, RESTORE, WARN, EDIT_MESSAGE, DELETE_MESSAGE, JOB_WARNING }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long adminId;
    private Long accountId;
    private Long requestId;
    private Long messageId;
    private String accountName;
    @Enumerated(EnumType.STRING)
    private Action action;
    @Column(length = 500)
    private String reason;
    private LocalDateTime createdAt;

    protected ModerationEvent() {}

    public ModerationEvent(Long adminId, Action action, User account, ServiceRequest job, Long messageId, String reason) {
        this.adminId = adminId;
        this.action = action;
        this.accountId = account == null ? null : account.getId();
        this.accountName = account == null ? null : account.getName();
        this.requestId = job == null ? null : job.getId();
        this.messageId = messageId;
        this.reason = reason;
        this.createdAt = LocalDateTime.now(ZoneId.of("Africa/Cairo"));
    }

    public Long getId() { return id; }
    public Long getAdminId() { return adminId; }
    public Long getAccountId() { return accountId; }
    public String getAccountName() { return accountName; }
    public Long getRequestId() { return requestId; }
    public Long getMessageId() { return messageId; }
    public Action getAction() { return action; }
    public String getReason() { return reason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
