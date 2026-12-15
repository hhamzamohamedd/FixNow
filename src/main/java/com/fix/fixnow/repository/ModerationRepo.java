package com.fix.fixnow.repository;

import com.fix.fixnow.model.ModerationEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ModerationRepo extends JpaRepository<ModerationEvent, Long> {
    List<ModerationEvent> findAllByOrderByIdDesc();
    List<ModerationEvent> findByAccountIdAndActionOrderByIdDesc(Long accountId, ModerationEvent.Action action);
}
