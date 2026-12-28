package com.fix.fixnow.repository;

import com.fix.fixnow.model.Part;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.util.Optional;

public interface PartRepo extends JpaRepository<Part, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Part> findLockedById(Long id);
}
