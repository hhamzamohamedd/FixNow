package com.fix.fixnow.repository;

import com.fix.fixnow.model.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockMovementRepo extends JpaRepository<StockMovement, Long> {
}
