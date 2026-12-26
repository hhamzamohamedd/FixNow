package com.fix.fixnow.controller;

import com.fix.fixnow.model.PhotoOwner;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.repository.MessageRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.security.SessionAuthConstants;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/photos")
public class PhotoController {
    private final ServiceRequestRepo requests;
    private final MessageRepo messages;

    public PhotoController(ServiceRequestRepo requests, MessageRepo messages) {
        this.requests = requests;
        this.messages = messages;
    }

    @GetMapping("/{kind:request|message}/{id}/{index}")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> photo(@PathVariable String kind, @PathVariable Long id,
                                        @PathVariable int index, HttpSession session) {
        Object viewer = session.getAttribute(SessionAuthConstants.AUTH_USER_ID);
        boolean admin = "ADMIN".equals(session.getAttribute(SessionAuthConstants.AUTH_ROLE));
        PhotoOwner owner;
        if ("message".equals(kind)) {
            var message = messages.findById(id).orElse(null);
            if (message == null || (!admin && (!participant(message.getRequest(), viewer)
                    || !(ServiceRequest.ACCEPTED.equals(message.getRequest().getStatus())
                    || ServiceRequest.COMPLETED.equals(message.getRequest().getStatus())))))
                return ResponseEntity.notFound().build();
            owner = message;
        } else {
            var job = requests.findById(id).orElse(null);
            if (job == null || (!admin && !participant(job, viewer))) return ResponseEntity.notFound().build();
            owner = job;
        }
        if (index < 0 || index >= owner.getPhotoCount()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
                .body(owner.photoAt(index));
    }

    private boolean participant(ServiceRequest job, Object viewer) {
        return job != null && viewer != null && (viewer.equals(job.getUser().getId())
                || (job.getTechnician() != null && job.getTechnician().getUser() != null
                && viewer.equals(job.getTechnician().getUser().getId())));
    }
}
