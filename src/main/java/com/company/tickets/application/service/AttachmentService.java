package com.company.tickets.application.service;

import com.company.tickets.domain.entity.Attachment;
import com.company.tickets.domain.repository.AttachmentRepository;
import com.company.tickets.domain.repository.TicketRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.infrastructure.storage.FileStorageService;
import com.company.tickets.presentation.dto.response.ResponseDTOs.AttachmentResponse;
import com.company.tickets.presentation.exception.ForbiddenException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class AttachmentService {

    private final AttachmentRepository attachmentRepository;
    private final TicketRepository ticketRepository;
    private final FileStorageService fileStorageService;

    public AttachmentResponse upload(Long ticketId, MultipartFile file, Long userId) {
        Long tenantId = TenantContext.getCurrentTenant();

        ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));

        String filePath = fileStorageService.store(file, tenantId, ticketId);

        Attachment attachment = Attachment.builder()
            .ticketId(ticketId)
            .fileName(file.getOriginalFilename())
            .fileUrl(filePath)
            .mimeType(file.getContentType())
            .fileSize(file.getSize())
            .uploadedBy(userId)
            .build();

        attachment = attachmentRepository.save(attachment);
        log.info("Attachment uploaded: attachmentId={}, ticketId={}", attachment.getId(), ticketId);
        return toResponse(attachment);
    }

    @Transactional(readOnly = true)
    public List<AttachmentResponse> findByTicket(Long ticketId) {
        Long tenantId = TenantContext.getCurrentTenant();
        ticketRepository.findByIdAndTenantId(ticketId, tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId));
        return attachmentRepository.findByTicketId(ticketId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public byte[] download(Long attachmentId, Long userId) {
        Long tenantId = TenantContext.getCurrentTenant();

        Attachment attachment = attachmentRepository.findById(attachmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId));

        ticketRepository.findByIdAndTenantId(attachment.getTicketId(), tenantId)
            .orElseThrow(() -> new ForbiddenException("Access denied to this attachment"));

        return fileStorageService.load(attachment.getFileUrl());
    }

    public void delete(Long attachmentId, Long userId) {
        Long tenantId = TenantContext.getCurrentTenant();

        Attachment attachment = attachmentRepository.findById(attachmentId)
            .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId));

        ticketRepository.findByIdAndTenantId(attachment.getTicketId(), tenantId)
            .orElseThrow(() -> new ForbiddenException("Access denied to this attachment"));

        fileStorageService.delete(attachment.getFileUrl());
        attachmentRepository.delete(attachment);
        log.info("Attachment deleted: attachmentId={}", attachmentId);
    }

    public String getFileName(Long attachmentId) {
        return attachmentRepository.findById(attachmentId)
            .map(Attachment::getFileName)
            .orElse("download");
    }

    public String getMimeType(Long attachmentId) {
        return attachmentRepository.findById(attachmentId)
            .map(Attachment::getMimeType)
            .orElse("application/octet-stream");
    }

    private AttachmentResponse toResponse(Attachment a) {
        return new AttachmentResponse(a.getId(), a.getTicketId(), a.getMessageId(),
            a.getFileName(), a.getMimeType(), a.getFileSize(), a.getCreatedAt());
    }
}
