package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.AttachmentService;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.response.ResponseDTOs.AttachmentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Attachments")
public class AttachmentController {

    private final AttachmentService attachmentService;

    @PostMapping("/tickets/{ticketId}/attachments")
    @Operation(summary = "Upload attachment to ticket")
    public ResponseEntity<AttachmentResponse> upload(@PathVariable Long ticketId,
                                                      @RequestParam("file") MultipartFile file) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(attachmentService.upload(ticketId, file, userId));
    }

    @GetMapping("/tickets/{ticketId}/attachments")
    @Operation(summary = "List ticket attachments")
    public ResponseEntity<List<AttachmentResponse>> listByTicket(@PathVariable Long ticketId) {
        return ResponseEntity.ok(attachmentService.findByTicket(ticketId));
    }

    @GetMapping("/attachments/{id}/download")
    @Operation(summary = "Download attachment")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        Long userId = TenantContext.getCurrentUser();
        byte[] data = attachmentService.download(id, userId);
        String fileName = attachmentService.getFileName(id);
        String mimeType = attachmentService.getMimeType(id);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(mimeType));
        headers.setContentDisposition(ContentDisposition.attachment().filename(fileName).build());

        return ResponseEntity.ok().headers(headers).body(data);
    }

    @DeleteMapping("/attachments/{id}")
    @Operation(summary = "Delete attachment")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long userId = TenantContext.getCurrentUser();
        attachmentService.delete(id, userId);
        return ResponseEntity.noContent().build();
    }
}
