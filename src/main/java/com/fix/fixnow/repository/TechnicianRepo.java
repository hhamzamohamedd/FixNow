package com.fix.fixnow.repository;

import com.fix.fixnow.model.Technician;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface TechnicianRepo extends JpaRepository<Technician, Long> {
    @Query("select t from Technician t join t.user u where t.available = ?1 and coalesce(u.suspended, false) = false")
    List<Technician> findByAvailable(boolean available);
    @Query("select count(t) from Technician t join t.user u where t.available = true " +
            "and coalesce(u.suspended, false) = false and u.role = com.fix.fixnow.model.Role.TECHNICIAN")
    long countAvailableRealTechnicians();
    Optional<Technician> findByUser_Id(Long userId);
}
