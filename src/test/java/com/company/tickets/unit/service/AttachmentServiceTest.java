package com.company.tickets.unit.service;

import com.company.tickets.application.service.AttachmentService;
import com.company.tickets.domain.entity.Attachment;
import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.TicketPriority;
import com.company.tickets.domain.enums.TicketStatus;
import com.company.tickets.domain.repository.AttachmentRepository;
import com.company.tickets.domain.repository.TicketRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.infrastructure.storage.FileStorageService;
import com.company.tickets.presentation.dto.response.ResponseDTOs.AttachmentResponse;
import com.company.tickets.presentation.exception.ForbiddenException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AttachmentService — upload de arquivo")
class AttachmentServiceTest {

    @Mock AttachmentRepository attachmentRepository;
    @Mock TicketRepository ticketRepository;
    @Mock FileStorageService fileStorageService;

    @InjectMocks AttachmentService attachmentService;

    static final Long TENANT_ID  = 1L;
    static final Long TICKET_ID  = 10L;
    static final Long USER_ID    = 5L;
    static final Long OTHER_TENANT_ID = 99L;

    @BeforeEach void setUp()    { TenantContext.setCurrentTenant(TENANT_ID); TenantContext.setCurrentUser(USER_ID); }
    @AfterEach  void tearDown() { TenantContext.clear(); }

    private Ticket openTicket() {
        return Ticket.builder()
                .id(TICKET_ID).tenantId(TENANT_ID).title("T").description("D")
                .status(TicketStatus.OPEN).priority(TicketPriority.MEDIUM)
                .customerId(USER_ID).build();
    }

    private Attachment savedAttachment(Long id) {
        Attachment a = new Attachment();
        a.setId(id);
        a.setTicketId(TICKET_ID);
        a.setFileName("document.pdf");
        a.setFileUrl("/uploads/1/10/uuid_document.pdf");
        a.setMimeType("application/pdf");
        a.setFileSize(1024L);
        a.setUploadedBy(USER_ID);
        a.setCreatedAt(LocalDateTime.now());
        return a;
    }

    private MultipartFile pdfFile() {
        return new MockMultipartFile(
                "file", "document.pdf", "application/pdf",
                new byte[1024]
        );
    }

    private MultipartFile largeFile() {
        return new MockMultipartFile(
                "file", "big.pdf", "application/pdf",
                new byte[11 * 1024 * 1024]
        );
    }

    private MultipartFile invalidTypeFile() {
        return new MockMultipartFile(
                "file", "script.exe", "application/x-executable",
                new byte[512]
        );
    }

    @Test
    @DisplayName("upload — PDF válido: retorna AttachmentResponse com metadados corretos")
    void uploadPdfSuccess() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        when(fileStorageService.store(any(), eq(TENANT_ID), eq(TICKET_ID)))
                .thenReturn("/uploads/1/10/uuid_document.pdf");
        when(attachmentRepository.save(any())).thenAnswer(inv -> {
            Attachment a = inv.getArgument(0);
            a.setId(1L);
            return a;
        });

        AttachmentResponse response = attachmentService.upload(TICKET_ID, pdfFile(), USER_ID);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.ticketId()).isEqualTo(TICKET_ID);
        assertThat(response.fileName()).isEqualTo("document.pdf");
        assertThat(response.mimeType()).isEqualTo("application/pdf");
        assertThat(response.fileSize()).isEqualTo(1024L);
        verify(fileStorageService).store(any(), eq(TENANT_ID), eq(TICKET_ID));
        verify(attachmentRepository).save(any());
    }

    @Test
    @DisplayName("upload — retorna messageId null quando não vinculado a mensagem")
    void uploadReturnsNullMessageId() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        when(fileStorageService.store(any(), any(), any()))
                .thenReturn("/uploads/path");
        when(attachmentRepository.save(any())).thenAnswer(inv -> {
            Attachment a = inv.getArgument(0);
            a.setId(2L);
            return a;
        });

        AttachmentResponse response = attachmentService.upload(TICKET_ID, pdfFile(), USER_ID);

        assertThat(response.messageId()).isNull();
    }

    @Test
    @DisplayName("upload — persiste uploadedBy com userId do uploader")
    void uploadStoresUploaderId() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        when(fileStorageService.store(any(), any(), any()))
                .thenReturn("/uploads/path");
        when(attachmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        attachmentService.upload(TICKET_ID, pdfFile(), USER_ID);

        verify(attachmentRepository).save(argThat(a -> USER_ID.equals(a.getUploadedBy())));
    }

    @Test
    @DisplayName("upload — ticket não encontrado no tenant → ResourceNotFoundException")
    void uploadTicketNotFound() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> attachmentService.upload(TICKET_ID, pdfFile(), USER_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(fileStorageService, never()).store(any(), any(), any());
    }

    @Test
    @DisplayName("upload — FileStorageService valida tipo de arquivo inválido")
    void uploadInvalidMimeType() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        doThrow(new com.company.tickets.presentation.exception.BusinessException("File type not allowed"))
                .when(fileStorageService).store(any(), any(), any());

        assertThatThrownBy(() -> attachmentService.upload(TICKET_ID, invalidTypeFile(), USER_ID))
                .isInstanceOf(com.company.tickets.presentation.exception.BusinessException.class)
                .hasMessageContaining("File type not allowed");
    }

    @Test
    @DisplayName("upload — FileStorageService valida arquivo vazio")
    void uploadEmptyFile() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        MultipartFile emptyFile = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        doThrow(new com.company.tickets.presentation.exception.BusinessException("File is empty"))
                .when(fileStorageService).store(any(), any(), any());

        assertThatThrownBy(() -> attachmentService.upload(TICKET_ID, emptyFile, USER_ID))
                .isInstanceOf(com.company.tickets.presentation.exception.BusinessException.class)
                .hasMessageContaining("File is empty");
    }

    @Test
    @DisplayName("upload — FileStorageService valida arquivo maior que 10MB")
    void uploadFileTooLarge() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        doThrow(new com.company.tickets.presentation.exception.BusinessException("File exceeds maximum size"))
                .when(fileStorageService).store(any(), any(), any());

        assertThatThrownBy(() -> attachmentService.upload(TICKET_ID, largeFile(), USER_ID))
                .isInstanceOf(com.company.tickets.presentation.exception.BusinessException.class)
                .hasMessageContaining("File exceeds maximum size");
    }

    @Test
    @DisplayName("findByTicket — retorna lista de anexos do ticket")
    void findByTicketReturnsAttachments() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        when(attachmentRepository.findByTicketId(TICKET_ID))
                .thenReturn(List.of(savedAttachment(1L), savedAttachment(2L)));

        List<AttachmentResponse> result = attachmentService.findByTicket(TICKET_ID);

        assertThat(result).hasSize(2);
        assertThat(result).allMatch(a -> a.ticketId().equals(TICKET_ID));
    }

    @Test
    @DisplayName("findByTicket — ticket de outro tenant → ResourceNotFoundException (isolamento)")
    void findByTicketTenantIsolation() {
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> attachmentService.findByTicket(TICKET_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("download — retorna bytes do arquivo quando ticket pertence ao tenant")
    void downloadSuccess() {
        Attachment attachment = savedAttachment(1L);
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(attachment));
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        when(fileStorageService.load(anyString())).thenReturn(new byte[]{1, 2, 3});

        byte[] result = attachmentService.download(1L, USER_ID);

        assertThat(result).hasSize(3);
    }

    @Test
    @DisplayName("download — anexo de ticket de outro tenant → ForbiddenException")
    void downloadCrossTenanForbidden() {
        Attachment attachment = savedAttachment(1L);
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(attachment));
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> attachmentService.download(1L, USER_ID))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Access denied");
    }

    @Test
    @DisplayName("delete — remove arquivo do storage e registro do banco")
    void deleteSuccess() {
        Attachment attachment = savedAttachment(1L);
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(attachment));
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.of(openTicket()));
        doNothing().when(fileStorageService).delete(anyString());

        attachmentService.delete(1L, USER_ID);

        verify(fileStorageService).delete(attachment.getFileUrl());
        verify(attachmentRepository).delete(attachment);
    }

    @Test
    @DisplayName("delete — anexo de outro tenant → ForbiddenException (sem deletar nada)")
    void deleteCrossTenantForbidden() {
        Attachment attachment = savedAttachment(1L);
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(attachment));
        when(ticketRepository.findByIdAndTenantId(TICKET_ID, TENANT_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> attachmentService.delete(1L, USER_ID))
                .isInstanceOf(ForbiddenException.class);

        verify(fileStorageService, never()).delete(anyString());
        verify(attachmentRepository, never()).delete(any());
    }

    @Test
    @DisplayName("getFileName — retorna nome do arquivo ou 'download' se não encontrado")
    void getFileNameFallback() {
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(savedAttachment(1L)));
        assertThat(attachmentService.getFileName(1L)).isEqualTo("document.pdf");

        when(attachmentRepository.findById(999L)).thenReturn(Optional.empty());
        assertThat(attachmentService.getFileName(999L)).isEqualTo("download");
    }

    @Test
    @DisplayName("getMimeType — retorna MIME do arquivo ou 'application/octet-stream' se não encontrado")
    void getMimeTypeFallback() {
        when(attachmentRepository.findById(1L)).thenReturn(Optional.of(savedAttachment(1L)));
        assertThat(attachmentService.getMimeType(1L)).isEqualTo("application/pdf");

        when(attachmentRepository.findById(999L)).thenReturn(Optional.empty());
        assertThat(attachmentService.getMimeType(999L)).isEqualTo("application/octet-stream");
    }
}
