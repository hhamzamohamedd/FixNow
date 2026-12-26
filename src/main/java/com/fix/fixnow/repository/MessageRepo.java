package com.fix.fixnow.repository;

import com.fix.fixnow.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MessageRepo extends JpaRepository<Message, Long> {
    interface Notice {
        Long getId();
        Long getJob();
        String getSenderName();
        String getContent();
        String getStatus();
    }

    @org.springframework.data.jpa.repository.Query("""
            select m.id as id, m.request.id as job, m.sender.name as senderName,
                   m.content as content, m.request.status as status
            from Message m where m.receiver.id = ?1 and m.unread = true
            and m.id in (select max(n.id) from Message n
                         where n.receiver.id = ?1 and n.unread = true group by n.request.id)
            order by m.id desc
            """)
    List<Notice> notifications(Long receiver);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("""
            update Message m set m.unread = false where m.receiver.id = ?1
            and m.request.id = ?2 and m.id <= ?3 and m.unread = true
            """)
    void markRead(Long receiver, Long job, Long through);

    List<Message> findByRequest_StatusOrderByTimestampDescIdDesc(String status);
    boolean existsBySender_IdOrReceiver_Id(Long sender, Long receiver);
    List<Message> findByRequestId(Long requestId);
    List<Message> findByRequest_IdOrderByTimestampAscIdAsc(Long requestId);
}
