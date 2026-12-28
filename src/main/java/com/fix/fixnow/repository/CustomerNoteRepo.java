package com.fix.fixnow.repository;

import com.fix.fixnow.model.CustomerNote;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerNoteRepo extends JpaRepository<CustomerNote, Long> {
}
