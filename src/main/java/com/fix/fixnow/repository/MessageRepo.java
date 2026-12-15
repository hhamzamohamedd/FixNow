package com.fix.fixnow.repository;

import com.fix.fixnow.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MessageRepo extends JpaRepository<Message, Long> {
    List<Message> findByRequest_StatusOrderByTimestampDescIdDesc(String status);
    boolean existsBySender_IdOrReceiver_Id(Long sender, Long receiver);
    List<Message> findByRequestId(Long requestId);
    List<Message> findByRequest_IdOrderByTimestampAscIdAsc(Long requestId);
}
