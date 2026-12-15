package com.fix.fixnow.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Embeddable
public class JobWarning {
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");

    @Column(length = 500)
    private String warningMessage;
    private Integer warningRating;
    private LocalDateTime warningSentAt;
    private LocalDateTime warningAcknowledgedAt;

    protected JobWarning() {}

    JobWarning(String message, int rating) {
        warningMessage = message;
        warningRating = rating;
        warningSentAt = LocalDateTime.now(CAIRO);
    }

    public String getMessage() { return warningMessage; }
    public Integer getRating() { return warningRating; }
    public LocalDateTime getSentAt() { return warningSentAt; }
    public LocalDateTime getAcknowledgedAt() { return warningAcknowledgedAt; }

    public void acknowledge() {
        if (warningAcknowledgedAt == null) warningAcknowledgedAt = LocalDateTime.now(CAIRO);
    }
}
