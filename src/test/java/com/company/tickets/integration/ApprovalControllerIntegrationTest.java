package com.company.tickets.integration;

import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.entity.ApprovalRequest;
import com.company.tickets.domain.enums.*;
import com.company.tickets.domain.repository.ApprovalRequestRepository;
import com.company.tickets.domain.repository.TicketRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("ApprovalController — integration tests")
class ApprovalControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired TicketRepository ticketRepository;
    @Autowired ApprovalRequestRepository approvalRequestRepository;

    private Ticket criticalTicket() {
        return ticketRepository.save(Ticket.builder()
                .tenantId(tenant.getId()).title("CRÍTICO").description("Produção parada")
                .status(TicketStatus.OPEN).priority(TicketPriority.CRITICAL)
                .customerId(customerUser.getId()).build());
    }

    private Long createPendingApproval(Ticket ticket) {
        ApprovalRequest ar = approvalRequestRepository.save(ApprovalRequest.builder()
                .tenantId(tenant.getId())
                .ticketId(ticket.getId())
                .requesterId(customerUser.getId())
                .status(ApprovalStatus.PENDING)
                .justification("Ticket CRITICAL requer aprovação")
                .build());
        return ar.getId();
    }

    @Test
    @DisplayName("[R-ESC] Fluxo completo: ticket CRITICAL → approval PENDING → MANAGER aprova → CLOSED")
    void fullCriticalFlow() throws Exception {

        String createResp = mockMvc.perform(post("/api/v1/tickets")
                        .header("Authorization", tokenFor(customerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "CRÍTICO: DB fora", "description", "Produção parada", "priority", "CRITICAL"
                        ))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long ticketId = objectMapper.readTree(createResp).get("id").asLong();

        mockMvc.perform(post("/api/v1/tickets/" + ticketId + "/assign")
                        .header("Authorization", tokenFor(agentUser))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("IN_PROGRESS")));

        mockMvc.perform(post("/api/v1/tickets/" + ticketId + "/resolve")
                        .header("Authorization", tokenFor(agentUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("resolution", "Problema resolvido"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("RESOLVED")));

        mockMvc.perform(post("/api/v1/tickets/" + ticketId + "/close")
                        .header("Authorization", tokenFor(adminUser)))
                .andExpect(status().isBadRequest());

        Long approvalId = approvalRequestRepository
                .findByTicketIdAndStatus(ticketId, ApprovalStatus.PENDING)
                .orElseThrow(() -> new AssertionError("Expected auto-created PENDING approval for CRITICAL ticket"))
                .getId();

        mockMvc.perform(post("/api/v1/approvals/" + approvalId + "/approve")
                        .header("Authorization", tokenFor(managerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "notes", "Prioridade confirmada — pode fechar"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.approverNotes", is("Prioridade confirmada — pode fechar")));

        mockMvc.perform(post("/api/v1/tickets/" + ticketId + "/close")
                        .header("Authorization", tokenFor(adminUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("CLOSED")));
    }

    @Test
    @DisplayName("[R-ESC] Fluxo rejeição: MANAGER rejeita com justificativa → ticket não avança para CLOSED")
    void rejectionFlow() throws Exception {
        Ticket ticket = criticalTicket();
        Long approvalId = createPendingApproval(ticket);

        mockMvc.perform(post("/api/v1/approvals/" + approvalId + "/reject")
                        .header("Authorization", tokenFor(managerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "justification", "Prioridade atribuída incorretamente"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REJECTED")));

        Ticket resolved = ticketRepository.save(Ticket.builder()
                .tenantId(tenant.getId()).title("T").description("D")
                .status(TicketStatus.RESOLVED).priority(TicketPriority.CRITICAL)
                .customerId(customerUser.getId()).build());
        mockMvc.perform(post("/api/v1/tickets/" + resolved.getId() + "/close")
                        .header("Authorization", tokenFor(adminUser)))
                .andExpect(status().isBadRequest());
    }

    @Nested
    @DisplayName("POST /approvals — criação manual")
    class CreateApproval {

        @Test
        @DisplayName("[P3] MANAGER cria approval — 201 PENDING")
        void managerCreates() throws Exception {
            Ticket t = criticalTicket();
            mockMvc.perform(post("/api/v1/approvals")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "ticketId", t.getId(), "justification", "MANAGER criando"
                            ))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status", is("PENDING")));
        }

        @Test
        @DisplayName("[P3] ADMIN cria approval — 201")
        void adminCreates() throws Exception {
            Ticket t = criticalTicket();
            mockMvc.perform(post("/api/v1/approvals")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "ticketId", t.getId(), "justification", "ADMIN criando"
                            ))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("[P2] AGENT NÃO cria approval — 403")
        void agentCannotCreate() throws Exception {
            Ticket t = criticalTicket();
            mockMvc.perform(post("/api/v1/approvals")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "ticketId", t.getId(), "justification", "Tentativa"
                            ))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P1] CUSTOMER NÃO cria approval — 403")
        void customerCannotCreate() throws Exception {
            Ticket t = criticalTicket();
            mockMvc.perform(post("/api/v1/approvals")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "ticketId", t.getId(), "justification", "Tentativa"
                            ))))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("POST /approve e /reject — apenas MANAGER")
    class ApproveReject {

        @Test
        @DisplayName("[P3] MANAGER aprova com notes — 200 APPROVED")
        void managerApproves() throws Exception {
            Long id = createPendingApproval(criticalTicket());
            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "Aprovado"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("APPROVED")))
                    .andExpect(jsonPath("$.approverNotes", is("Aprovado")));
        }

        @Test
        @DisplayName("[P3] MANAGER rejeita com justificativa — 200 REJECTED")
        void managerRejects() throws Exception {
            Long id = createPendingApproval(criticalTicket());
            mockMvc.perform(post("/api/v1/approvals/" + id + "/reject")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("justification", "Prioridade errada"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("REJECTED")));
        }

        @Test
        @DisplayName("[P3] ADMIN NÃO aprova — 403 (exclusivo MANAGER)")
        void adminCannotApprove() throws Exception {
            Long id = createPendingApproval(criticalTicket());
            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "tentativa"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P2] AGENT NÃO aprova — 403")
        void agentCannotApprove() throws Exception {
            Long id = createPendingApproval(criticalTicket());
            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "tentativa"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P1] CUSTOMER NÃO aprova — 403")
        void customerCannotApprove() throws Exception {
            Long id = createPendingApproval(criticalTicket());
            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "tentativa"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[R-ESC] Approval já decidido não pode ser aprovado novamente — 400")
        void cannotApproveAlreadyDecided() throws Exception {
            Long id = createPendingApproval(criticalTicket());

            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "primeira"))))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/v1/approvals/" + id + "/approve")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("notes", "segunda tentativa"))))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("GET /approvals — visibilidade")
    class ListApprovals {

        @Test
        @DisplayName("[P3] MANAGER lista — 200")
        void managerLists() throws Exception {
            mockMvc.perform(get("/api/v1/approvals")
                            .header("Authorization", tokenFor(managerUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("[P3] ADMIN lista — 200")
        void adminLists() throws Exception {
            mockMvc.perform(get("/api/v1/approvals")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("[P2] AGENT NÃO lista — 403")
        void agentCannotList() throws Exception {
            mockMvc.perform(get("/api/v1/approvals")
                            .header("Authorization", tokenFor(agentUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P1] CUSTOMER NÃO lista — 403")
        void customerCannotList() throws Exception {
            mockMvc.perform(get("/api/v1/approvals")
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("[R-ESC] Ticket CRITICAL cria ApprovalRequest PENDING automaticamente (async ~2s)")
    void criticalAutoApproval() throws Exception {
        mockMvc.perform(post("/api/v1/tickets")
                        .header("Authorization", tokenFor(customerUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "CRÍTICO: sistema fora", "description", "Prod parada", "priority", "CRITICAL"
                        ))))
                .andExpect(status().isCreated());

        Thread.sleep(2000);

        mockMvc.perform(get("/api/v1/approvals")
                        .header("Authorization", tokenFor(managerUser))
                        .param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", greaterThan(0)));
    }
}
