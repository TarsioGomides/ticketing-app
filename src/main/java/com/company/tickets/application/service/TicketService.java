package com.company.tickets.application.service;

import com.company.tickets.application.async.TicketProcessingService;
import com.company.tickets.domain.entity.*;
import com.company.tickets.domain.enums.*;
import com.company.tickets.domain.repository.*;
import com.company.tickets.infrastructure.persistence.specification.TicketSpecification;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.TicketDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ForbiddenException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class TicketService {

    private final TicketRepository ticketRepository;
    private final TicketMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final TicketProcessingService processingService;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public Page<TicketResponse> findAll(TicketStatus status, TicketPriority priority,
                                        Long categoryId, Long agentId,
                                        LocalDateTime from, LocalDateTime to,
                                        boolean orderByPriority,
                                        Pageable pageable) {
        Specification<Ticket> spec = Specification.where(TicketSpecification.forCurrentTenant())
                .and(TicketSpecification.hasStatus(status))
                .and(TicketSpecification.hasPriority(priority))
                .and(TicketSpecification.hasCategoryId(categoryId))
                .and(TicketSpecification.hasAgentId(agentId))
                .and(TicketSpecification.createdAfter(from))
                .and(TicketSpecification.createdBefore(to));

        if (orderByPriority) {

            spec = spec.and(TicketSpecification.orderByPriorityDesc());
            Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
            return ticketRepository.findAll(spec, unsorted).map(this::toResponse);
        }

        return ticketRepository.findAll(spec, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public TicketResponse findById(Long id, Long requesterId, Role requesterRole) {
        Ticket ticket = getTicketForCurrentTenant(id);

        if (requesterRole == Role.CUSTOMER && !ticket.getCustomerId().equals(requesterId)) {
            throw new ForbiddenException("Access denied");
        }
        return toResponse(ticket);
    }

    @Transactional(readOnly = true)
    public Page<TicketResponse> findMyTickets(Long customerId, Pageable pageable) {
        Long tenantId = TenantContext.getCurrentTenant();
        return ticketRepository
                .findByCustomerIdAndTenantId(customerId, tenantId, pageable)
                .map(this::toResponse);
    }

    public TicketResponse create(CreateTicketRequest request, Long customerId) {
        Long tenantId = TenantContext.getCurrentTenant();

        Ticket newTicket = Ticket.builder()
                .tenantId(tenantId)
                .title(request.title())
                .description(request.description())
                .priority(request.priority() != null ? request.priority() : TicketPriority.MEDIUM)
                .categoryId(request.categoryId())
                .customerId(customerId)
                .build();

        if (request.categoryId() != null) {
            categoryRepository.findByIdAndTenantId(request.categoryId(), tenantId)
                    .ifPresent(cat ->
                            newTicket.setSlaDeadline(LocalDateTime.now().plusHours(cat.getSlaHours()))
                    );
        }

        Ticket ticket = ticketRepository.save(newTicket);

        addSystemMessage(ticket.getId(), "Ticket #" + ticket.getId() + " created.");
        processingService.processNewTicketAsync(ticket.getId(), tenantId);

        log.info("Ticket created: ticketId={}, tenantId={}, priority={}",
                ticket.getId(), tenantId, ticket.getPriority());

        return toResponse(ticket);
    }

    public TicketResponse update(Long id, UpdateTicketRequest request, Long userId, Role role) {
        Ticket ticket = getTicketForCurrentTenant(id);

        if (role == Role.CUSTOMER && !ticket.getCustomerId().equals(userId)) {
            throw new ForbiddenException("You can only update your own tickets");
        }

        if (request.title() != null) ticket.setTitle(request.title());
        if (request.description() != null) ticket.setDescription(request.description());
        if (request.priority() != null) ticket.setPriority(request.priority());
        if (request.categoryId() != null) ticket.setCategoryId(request.categoryId());

        return toResponse(ticketRepository.save(ticket));
    }

    public TicketResponse assign(Long id, AssignTicketRequest request, Long requesterId, Role role) {
        Ticket ticket = getTicketForCurrentTenant(id);
        Long tenantId = TenantContext.getCurrentTenant();

        Long agentId = (request.agentId() != null) ? request.agentId() : requesterId;

        userRepository.findByIdAndTenantIdAndDeletedFalse(agentId, tenantId)
                .filter(u -> u.getRole() == Role.AGENT || u.getRole() == Role.ADMIN || u.getRole() == Role.MANAGER)
                .orElseThrow(() -> new BusinessException("Invalid agent id: " + agentId));

        ticket.setAgentId(agentId);
        ticket = transitionStatus(ticket, TicketStatus.IN_PROGRESS, requesterId);

        addSystemMessage(id, "Ticket assigned to agent #" + agentId);
        notificationService.notifyAsync(ticket.getCustomerId(), tenantId,
                "Ticket #" + id + " is being handled", "Your ticket is now in progress.");

        return toResponse(ticketRepository.save(ticket));
    }

    public TicketMessageResponse addMessage(Long ticketId, AddMessageRequest request, Long senderId, Role role) {
        Ticket ticket = getTicketForCurrentTenant(ticketId);

        if (role == Role.CUSTOMER && !ticket.getCustomerId().equals(senderId)) {
            throw new ForbiddenException("Access denied");
        }

        MessageType type = (role == Role.CUSTOMER) ? MessageType.USER : MessageType.AGENT;

        TicketMessage message = TicketMessage.builder()
                .ticketId(ticketId)
                .senderId(senderId)
                .content(request.content())
                .type(type)
                .build();

        message = messageRepository.save(message);
        return toMessageResponse(message);
    }

    @Transactional(readOnly = true)
    public List<TicketMessageResponse> getMessages(Long ticketId, Long requesterId, Role requesterRole) {
        Ticket ticket = getTicketForCurrentTenant(ticketId);

        if (requesterRole == Role.CUSTOMER && !ticket.getCustomerId().equals(requesterId)) {
            throw new ForbiddenException("Access denied");
        }
        return messageRepository.findByTicketIdOrderByCreatedAtAsc(ticketId)
                .stream().map(this::toMessageResponse).toList();
    }

    public TicketResponse resolve(Long id, ResolveTicketRequest request, Long userId) {
        Ticket ticket = getTicketForCurrentTenant(id);

        ticket = transitionStatus(ticket, TicketStatus.RESOLVED, userId);
        ticket.setResolvedAt(LocalDateTime.now());

        addSystemMessage(id, "Ticket resolved: " + request.resolution());
        notificationService.notifyAsync(ticket.getCustomerId(), ticket.getTenantId(),
                "Ticket #" + id + " resolved", request.resolution());

        return toResponse(ticketRepository.save(ticket));
    }

    public TicketResponse close(Long id, Long userId) {
        Ticket ticket = getTicketForCurrentTenant(id);

        if (ticket.getPriority() == TicketPriority.CRITICAL) {
            boolean hasApproval = approvalRequestRepository
                    .existsByTicketIdAndStatus(id, ApprovalStatus.APPROVED);
            if (!hasApproval) {
                throw new BusinessException(
                        "Ticket #" + id + " is CRITICAL — MANAGER approval is required before closing");
            }
        }

        ticket = transitionStatus(ticket, TicketStatus.CLOSED, userId);
        ticket.setClosedAt(LocalDateTime.now());
        addSystemMessage(id, "Ticket closed.");
        return toResponse(ticketRepository.save(ticket));
    }

    public TicketResponse reopen(Long id, ReopenTicketRequest request, Long userId, Role role) {
        Ticket ticket = getTicketForCurrentTenant(id);

        if (role == Role.CUSTOMER && !ticket.getCustomerId().equals(userId)) {
            throw new ForbiddenException("Access denied");
        }
        ticket = transitionStatus(ticket, TicketStatus.REOPENED, userId);
        ticket.setResolvedAt(null);
        ticket.setClosedAt(null);

        String reason = request.reason() != null ? request.reason() : "Ticket reopened.";
        addSystemMessage(id, reason);
        return toResponse(ticketRepository.save(ticket));
    }

    public TicketResponse cancel(Long id, Long userId, Role role) {
        Ticket ticket = getTicketForCurrentTenant(id);

        if (role == Role.CUSTOMER && !ticket.getCustomerId().equals(userId)) {
            throw new ForbiddenException("Access denied");
        }
        ticket = transitionStatus(ticket, TicketStatus.CANCELLED, userId);
        addSystemMessage(id, "Ticket cancelled.");
        return toResponse(ticketRepository.save(ticket));
    }

    private Ticket transitionStatus(Ticket ticket, TicketStatus next, Long userId) {
        if (!ticket.getStatus().canTransitionTo(next)) {
            throw new BusinessException(
                    "Cannot transition from " + ticket.getStatus() + " to " + next);
        }
        ticket.setStatus(next);
        return ticket;
    }

    private Ticket getTicketForCurrentTenant(Long id) {
        Long tenantId = TenantContext.getCurrentTenant();
        return ticketRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id));
    }

    private void addSystemMessage(Long ticketId, String content) {
        messageRepository.save(TicketMessage.builder()
                .ticketId(ticketId)
                .type(MessageType.SYSTEM)
                .content(content)
                .build());
    }

    public TicketResponse toResponse(Ticket t) {
        return new TicketResponse(
                t.getId(), t.getTenantId(), t.getTitle(), t.getDescription(),
                t.getStatus(), t.getPriority(),
                t.getCategoryId(),
                t.getCategory() != null ? t.getCategory().getName() : null,
                t.getCustomerId(),
                t.getCustomer() != null ? t.getCustomer().getName() : null,
                t.getAgentId(),
                t.getAgent() != null ? t.getAgent().getName() : null,
                t.getProcessingStatus(),
                t.getSlaDeadline(), t.getResolvedAt(), t.getClosedAt(),
                t.getCreatedAt(), t.getUpdatedAt()
        );
    }

    private TicketMessageResponse toMessageResponse(TicketMessage m) {
        List<AttachmentResponse> attachments = m.getAttachments() == null ? List.of() :
                m.getAttachments().stream()
                .map(a -> new AttachmentResponse(a.getId(), a.getTicketId(), a.getMessageId(),
                        a.getFileName(), a.getMimeType(), a.getFileSize(), a.getCreatedAt()))
                .toList();
        return new TicketMessageResponse(
                m.getId(), m.getTicketId(), m.getSenderId(),
                m.getSender() != null ? m.getSender().getName() : null,
                m.getContent(), m.getType(), m.getCreatedAt(), attachments
        );
    }
}
