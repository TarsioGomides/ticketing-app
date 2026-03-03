package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.TicketService;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.enums.TicketPriority;
import com.company.tickets.domain.enums.TicketStatus;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.TicketDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Tickets")
public class TicketController {

    private final TicketService ticketService;

    @GetMapping("/tickets")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','AGENT','MANAGER')")
    @Operation(summary = "List all tickets with filters")
    public ResponseEntity<Page<TicketResponse>> findAll(
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long agentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false, defaultValue = "false") boolean orderByPriority,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(ticketService.findAll(status, priority, categoryId, agentId, from, to, orderByPriority, pageable));
    }

    @GetMapping("/my/tickets")
    @Operation(summary = "List my own tickets (customer)")
    public ResponseEntity<Page<TicketResponse>> myTickets(
            @PageableDefault(size = 20) Pageable pageable) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.findMyTickets(userId, pageable));
    }

    @GetMapping("/tickets/{id}")
    @Operation(summary = "Get ticket by ID")
    public ResponseEntity<TicketResponse> findById(@PathVariable Long id, Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.findById(id, userId, extractRole(auth)));
    }

    @PostMapping("/tickets")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER','CUSTOMER')")
    @Operation(summary = "Create ticket")
    public ResponseEntity<TicketResponse> create(@RequestBody @Valid CreateTicketRequest request) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(ticketService.create(request, userId));
    }

    @PutMapping("/tickets/{id}")
    @Operation(summary = "Update ticket")
    public ResponseEntity<TicketResponse> update(@PathVariable Long id,
                                                 @RequestBody @Valid UpdateTicketRequest request,
                                                 Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.update(id, request, userId, extractRole(auth)));
    }

    @PostMapping("/tickets/{id}/assign")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','AGENT')")
    @Operation(summary = "Assign ticket to agent — ADMIN atribui para qualquer agent; AGENT se auto-atribui")
    public ResponseEntity<TicketResponse> assign(@PathVariable Long id,
                                                 @RequestBody AssignTicketRequest request,
                                                 Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.assign(id, request, userId, extractRole(auth)));
    }

    @PostMapping("/tickets/{id}/messages")
    @Operation(summary = "Add message to ticket")
    public ResponseEntity<TicketMessageResponse> addMessage(@PathVariable Long id,
                                                            @RequestBody @Valid AddMessageRequest request,
                                                            Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ticketService.addMessage(id, request, userId, extractRole(auth)));
    }

    @GetMapping("/tickets/{id}/messages")
    @Operation(summary = "Get ticket messages")
    public ResponseEntity<List<TicketMessageResponse>> getMessages(@PathVariable Long id, Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.getMessages(id, userId, extractRole(auth)));
    }

    @PostMapping("/tickets/{id}/resolve")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','AGENT')")
    @Operation(summary = "Resolve ticket — apenas AGENT (ou SUPER_ADMIN)")
    public ResponseEntity<TicketResponse> resolve(@PathVariable Long id,
                                                  @RequestBody @Valid ResolveTicketRequest request) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.resolve(id, request, userId));
    }

    @PostMapping("/tickets/{id}/close")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
    @Operation(summary = "Close ticket")
    public ResponseEntity<TicketResponse> close(@PathVariable Long id) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.close(id, userId));
    }

    @PostMapping("/tickets/{id}/reopen")
    @Operation(summary = "Reopen ticket")
    public ResponseEntity<TicketResponse> reopen(@PathVariable Long id,
                                                 @RequestBody ReopenTicketRequest request,
                                                 Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.reopen(id, request, userId, extractRole(auth)));
    }

    @PostMapping("/tickets/{id}/cancel")
    @Operation(summary = "Cancel ticket")
    public ResponseEntity<TicketResponse> cancel(@PathVariable Long id, Authentication auth) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(ticketService.cancel(id, userId, extractRole(auth)));
    }

    private Role extractRole(Authentication auth) {
        return Role.valueOf(auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", ""));
    }
}
