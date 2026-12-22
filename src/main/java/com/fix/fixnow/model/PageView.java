package com.fix.fixnow.model;

import jakarta.persistence.*;
import java.time.Instant;

/** A privacy-light first-party page view. We intentionally do not store IP addresses. */
@Entity
@Table(name = "page_views", indexes = {
        @Index(name = "idx_page_viewed_at", columnList = "viewedAt"),
        @Index(name = "idx_page_visitor", columnList = "visitorId")
})
public class PageView {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 500)
    private String path;

    @Column(nullable = false, length = 64)
    private String visitorId;

    @Column(nullable = false)
    private Instant viewedAt = Instant.now();

    public PageView() { }

    public PageView(String path, String visitorId) {
        this.path = path;
        this.visitorId = visitorId;
    }

    public Long getId() { return id; }
    public String getPath() { return path; }
    public String getVisitorId() { return visitorId; }
    public Instant getViewedAt() { return viewedAt; }
}
