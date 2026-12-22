package com.fix.fixnow.service;

import com.fix.fixnow.dto.MessageResponseDTO;
import com.fix.fixnow.exception.BadRequestException;
import com.fix.fixnow.exception.ResourceNotFoundException;
import com.fix.fixnow.model.Message;
import com.fix.fixnow.model.ServiceRequest;
import com.fix.fixnow.model.Technician;
import com.fix.fixnow.model.User;
import com.fix.fixnow.repository.MessageRepo;
import com.fix.fixnow.repository.ServiceRequestRepo;
import com.fix.fixnow.repository.UserRepo;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ChatService {

    private final MessageRepo messageRepo;
    private final UserRepo userRepo;
    private final ServiceRequestRepo serviceRequestRepo;

    public ChatService(MessageRepo messageRepo, UserRepo userRepo, ServiceRequestRepo serviceRequestRepo) {
        this.messageRepo = messageRepo;
        this.userRepo = userRepo;
        this.serviceRequestRepo = serviceRequestRepo;
    }

    public List<MessageRepo.Notice> notifications(Long receiver) {
        return messageRepo.notifications(receiver);
    }

    @Transactional
    public void markRead(Long receiver, Long job, Long through) {
        messageRepo.markRead(receiver, job, through);
    }

    @Transactional
    public MessageResponseDTO sendMessage(Long senderId, Long receiverId, Long requestId, String content,
                                          List<org.springframework.web.multipart.MultipartFile> photos) {
        if (senderId == null) {
            throw new AccessDeniedException("Authentication required");
        }
        if (receiverId == null || requestId == null || content == null || content.length() > 500) {
            throw new BadRequestException("Provide a recipient, request, and up to 500 characters.");
        }
        if (senderId.equals(receiverId)) {
            throw new BadRequestException("Sender and receiver must be different");
        }

        User sender = userRepo.findById(senderId)
                .orElseThrow(() -> new ResourceNotFoundException("Sender not found"));

        User receiver = userRepo.findById(receiverId)
                .orElseThrow(() -> new ResourceNotFoundException("Receiver not found"));

        ServiceRequest request = serviceRequestRepo.findLockedById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        if (!isParticipant(request, senderId) || !isParticipant(request, receiverId)) {
            throw new AccessDeniedException("Chat is only available to request participants");
        }
        if (!ServiceRequest.ACCEPTED.equals(request.getStatus())) {
            throw new AccessDeniedException("Messages can only be sent while the job is accepted.");
        }
        if (request.isChatPaused()) throw new AccessDeniedException("Chat paused by an administrator.");

        Message message = new Message();
        message.attachPhotos(PhotoUploads.read(photos));
        if (content.isBlank() && message.getPhotoCount() == 0) {
            throw new BadRequestException("Write a message or attach a photo.");
        }
        message.setSender(sender);
        message.setReceiver(receiver);
        message.setRequest(request);
        message.setContent(content.strip());
        message.setTimestamp(System.currentTimeMillis());

        return toDto(messageRepo.save(message));
    }

    public record Conversation(boolean open, boolean paused, List<MessageResponseDTO> messages) {}

    @Transactional(readOnly = true)
    public Conversation getMessages(Long requestId, Long userId) {
        ServiceRequest request = serviceRequestRepo.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found"));

        if (!isParticipant(request, userId)) {
            throw new AccessDeniedException("Chat is only available to request participants");
        }

        boolean open = ServiceRequest.ACCEPTED.equals(request.getStatus());
        if (!open && !ServiceRequest.COMPLETED.equals(request.getStatus())) {
            throw new AccessDeniedException("Chat opens when the technician accepts this request.");
        }
        boolean paused = open && request.isChatPaused();
        return new Conversation(open && !paused, paused, messageRepo.findByRequest_IdOrderByTimestampAscIdAsc(requestId)
                .stream()
                .map(this::toDto)
                .toList());
    }

    private boolean isParticipant(ServiceRequest request, Long userId) {
        if (request == null || userId == null) {
            return false;
        }

        User customer = request.getUser();
        if (customer != null && userId.equals(customer.getId())) {
            return true;
        }

        Technician technician = request.getTechnician();
        return technician != null &&
                technician.getUser() != null &&
                userId.equals(technician.getUser().getId());
    }

    private MessageResponseDTO toDto(Message message) {
        return new MessageResponseDTO(
                message.getId(),
                message.getRequest() != null ? message.getRequest().getId() : null,
                message.getSender() != null ? message.getSender().getId() : null,
                message.getSender() != null ? message.getSender().getName() : null,
                message.getReceiver() != null ? message.getReceiver().getId() : null,
                message.getReceiver() != null ? message.getReceiver().getName() : null,
                message.getContent(),
                message.getTimestamp(), message.getPhotoCount()
        );
    }
}
