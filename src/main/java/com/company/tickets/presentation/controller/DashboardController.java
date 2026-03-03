package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.CategoryService;
import com.company.tickets.application.service.DashboardService;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Dashboard & Reports")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
public class DashboardController {

    private final DashboardService dashboardService;
    private final CategoryService categoryService;

    @GetMapping("/dashboard/summary")
    @Operation(summary = "Dashboard — contadores de tickets por status + approvals pendentes")
    public ResponseEntity<DashboardSummary> summary() {
        return ResponseEntity.ok(dashboardService.getSummary());
    }

    @GetMapping("/reports/tickets-by-status")
    @Operation(summary = "Relatório — contagem de tickets agrupada por status, com filtro de data")
    public ResponseEntity<TicketsByStatusReport> ticketsByStatus(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ResponseEntity.ok(dashboardService.ticketsByStatus(from, to));
    }

    @GetMapping("/reports/tickets-by-category")
    @Operation(summary = "Relatório — contagem de tickets agrupada por categoria, com filtro de data")
    public ResponseEntity<TicketsByCategoryReport> ticketsByCategory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ResponseEntity.ok(dashboardService.ticketsByCategory(from, to));
    }

    @GetMapping("/reports/sla-compliance")
    @Operation(summary = "Relatório — conformidade de SLA: tickets dentro/fora do prazo, taxa de compliance")
    public ResponseEntity<SlaComplianceReport> slaCompliance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ResponseEntity.ok(dashboardService.slaCompliance(from, to));
    }

    @GetMapping("/categories")
    @Operation(summary = "Listar categorias ativas do tenant")
    public ResponseEntity<List<CategoryResponse>> categories() {
        return ResponseEntity.ok(categoryService.findAll());
    }
}
