package com.fix.fixnow.repository;

import com.fix.fixnow.model.PageView;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface PageViewRepo extends JpaRepository<PageView, Long> {
    long countByViewedAtGreaterThanEqual(Instant from);
    long countDistinctVisitorIdByViewedAtGreaterThanEqual(Instant from);
    List<PageView> findByViewedAtGreaterThanEqualOrderByViewedAtDesc(Instant from);
}
