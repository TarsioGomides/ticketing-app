package com.company.tickets.integration;

import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.*;
import com.company.tickets.domain.repository.*;
import com.company.tickets.domain.entity.ApprovalRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("TicketController — integration tests")
class TicketControllerIntegrationTest extends BaseIntegrationTest {

    @Autowired TicketRepository ticketRepository;
    @Autowired ApprovalRequestRepository approvalRequestRepository;

    private Ticket ticket(TicketStatus status, TicketPriority priority, Long customerId) {
        return ticketRepository.save(Ticket.builder()
                .tenantId(tenant.getId()).title("Ticket").description("D")
                .status(status).priority(priority).customerId(customerId).build());
    }

    private Ticket inProgress(TicketPriority priority) {
        Ticket t = ticketRepository.save(Ticket.builder()
                .tenantId(tenant.getId()).title("T").description("D")
                .status(TicketStatus.IN_PROGRESS).priority(priority)
                .customerId(customerUser.getId()).agentId(agentUser.getId()).build());
        return t;
    }

    private Ticket resolved(TicketPriority priority) {
        return ticketRepository.save(Ticket.builder()
                .tenantId(tenant.getId()).title("T").description("D")
                .status(TicketStatus.RESOLVED).priority(priority)
                .customerId(customerUser.getId()).agentId(agentUser.getId()).build());
    }

    @Nested
    @DisplayName("POST /tickets — criar ticket")
    class CreateTicket {

        @Test
        @DisplayName("[P1] CUSTOMER cria — 201, status OPEN, processingStatus PENDING")
        void customerCreates() throws Exception {
            mockMvc.perform(post("/api/v1/tickets")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "title", "Login issue", "description", "Cannot login", "priority", "HIGH"
                            ))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status", is("OPEN")))
                    .andExpect(jsonPath("$.priority", is("HIGH")))
                    .andExpect(jsonPath("$.processingStatus", is("PENDING")));
        }

        @Test
        @DisplayName("[P2] AGENT NÃO pode criar ticket — 403")
        void agentCannotCreate() throws Exception {
            mockMvc.perform(post("/api/v1/tickets")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "title", "T", "description", "D", "priority", "LOW"
                            ))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P3] ADMIN cria — 201")
        void adminCreates() throws Exception {
            mockMvc.perform(post("/api/v1/tickets")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "title", "Admin ticket", "description", "D", "priority", "LOW"
                            ))))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("[R1] Ticket nasce com status OPEN")
        void statusInitiallyOpen() throws Exception {
            mockMvc.perform(post("/api/v1/tickets")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "title", "T", "description", "D", "priority", "MEDIUM"
                            ))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status", is("OPEN")));
        }
    }

    @Nested
    @DisplayName("GET /tickets — listar com filtros")
    class ListTickets {

        @Test
        @DisplayName("[P3] ADMIN lista todos — 200 com content[]")
        void adminLists() throws Exception {
            ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(get("/api/v1/tickets")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray());
        }

        @Test
        @DisplayName("[P2] AGENT lista todos do tenant — 200")
        void agentLists() throws Exception {
            mockMvc.perform(get("/api/v1/tickets")
                            .header("Authorization", tokenFor(agentUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("[P1] CUSTOMER não pode listar todos — 403")
        void customerBlocked() throws Exception {
            mockMvc.perform(get("/api/v1/tickets")
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[R4] Filtro ?status=OPEN — todos os resultados são OPEN")
        void filterByStatus() throws Exception {
            ticket(TicketStatus.OPEN, TicketPriority.MEDIUM, customerUser.getId());
            ticket(TicketStatus.RESOLVED, TicketPriority.MEDIUM, customerUser.getId());
            mockMvc.perform(get("/api/v1/tickets")
                            .header("Authorization", tokenFor(adminUser))
                            .param("status", "OPEN"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].status", everyItem(is("OPEN"))));
        }

        @Test
        @DisplayName("[R5] ?orderByPriority=true — CRITICAL primeiro, depois HIGH, MEDIUM, LOW")
        void orderByPriority() throws Exception {
            ticket(TicketStatus.OPEN, TicketPriority.LOW,      customerUser.getId());
            ticket(TicketStatus.OPEN, TicketPriority.CRITICAL, customerUser.getId());
            ticket(TicketStatus.OPEN, TicketPriority.MEDIUM,   customerUser.getId());
            ticket(TicketStatus.OPEN, TicketPriority.HIGH,     customerUser.getId());

            mockMvc.perform(get("/api/v1/tickets")
                            .header("Authorization", tokenFor(adminUser))
                            .param("orderByPriority", "true"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].priority", is("CRITICAL")))
                    .andExpect(jsonPath("$.content[1].priority", is("HIGH")))
                    .andExpect(jsonPath("$.content[2].priority", is("MEDIUM")))
                    .andExpect(jsonPath("$.content[3].priority", is("LOW")));
        }
    }

    @Nested
    @DisplayName("GET /tickets/{id} — buscar por ID")
    class GetById {

        @Test
        @DisplayName("[P2] AGENT vê qualquer ticket do tenant — 200")
        void agentSeesAny() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(get("/api/v1/tickets/" + t.getId())
                            .header("Authorization", tokenFor(agentUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("[P1] CUSTOMER vê o próprio — 200")
        void customerSeesOwn() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(get("/api/v1/tickets/" + t.getId())
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("[P1] CUSTOMER não vê ticket alheio — 403")
        void customerBlockedFromOthers() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.LOW, adminUser.getId());
            mockMvc.perform(get("/api/v1/tickets/" + t.getId())
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("GET /my/tickets — meus tickets")
    class MyTickets {

        @Test
        @DisplayName("[P1] CUSTOMER vê apenas os próprios")
        void customerSeesOnlyOwn() throws Exception {
            ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            ticket(TicketStatus.OPEN, TicketPriority.LOW, adminUser.getId());

            mockMvc.perform(get("/api/v1/my/tickets")
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].customerId",
                            is(customerUser.getId().intValue())));
        }
    }

    @Nested
    @DisplayName("POST /assign — atribuir agente")
    class AssignTicket {

        @Test
        @DisplayName("[R2] AGENT se auto-atribui — OPEN → IN_PROGRESS")
        void agentSelfAssigns() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.MEDIUM, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("IN_PROGRESS")))
                    .andExpect(jsonPath("$.agentId", is(agentUser.getId().intValue())));
        }

        @Test
        @DisplayName("[R2+P3] ADMIN atribui — IN_PROGRESS")
        void adminAssigns() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.MEDIUM, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("IN_PROGRESS")));
        }

        @Test
        @DisplayName("[P3] MANAGER NÃO pode atribuir — 403")
        void managerCannotAssign() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.MEDIUM, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P1] CUSTOMER NÃO pode atribuir — 403")
        void customerCannotAssign() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.MEDIUM, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[R2] AGENT atende ticket CRITICAL livremente — sem bloqueio de approval")
        void agentAssignsCriticalFreely() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.CRITICAL, customerUser.getId());

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("IN_PROGRESS")));
        }
    }

    @Nested
    @DisplayName("POST /resolve — resolver ticket")
    class ResolveTicket {

        @Test
        @DisplayName("[R1+P2] AGENT resolve IN_PROGRESS → RESOLVED com resolvedAt")
        void agentResolves() throws Exception {
            Ticket t = inProgress(TicketPriority.MEDIUM);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "Corrigido"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("RESOLVED")))
                    .andExpect(jsonPath("$.resolvedAt", notNullValue()));
        }

        @Test
        @DisplayName("[P2] AGENT resolve CRITICAL livremente — approval não bloqueia resolve")
        void agentResolvesCriticalFreely() throws Exception {
            Ticket t = inProgress(TicketPriority.CRITICAL);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "Resolvido"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("RESOLVED")));
        }

        @Test
        @DisplayName("[P3] ADMIN NÃO pode resolver — 403 (apenas AGENT resolve)")
        void adminCannotResolve() throws Exception {
            Ticket t = inProgress(TicketPriority.LOW);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "Tentativa"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[P3] MANAGER NÃO pode resolver — 403 (apenas AGENT resolve)")
        void managerCannotResolve() throws Exception {
            Ticket t = inProgress(TicketPriority.LOW);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(managerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "Tentativa"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[R1] OPEN → RESOLVED inválido — 400")
        void invalidTransition() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "Tentativa"))))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("POST /close — fechar ticket")
    class CloseTicket {

        @Test
        @DisplayName("[R1+P3] ADMIN fecha RESOLVED → CLOSED com closedAt")
        void adminClosesNormal() throws Exception {
            Ticket t = resolved(TicketPriority.HIGH);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("CLOSED")))
                    .andExpect(jsonPath("$.closedAt", notNullValue()));
        }

        @Test
        @DisplayName("[R-ESC] CRITICAL sem approval APPROVED — close bloqueado 400")
        void criticalBlockedWithoutApproval() throws Exception {
            Ticket t = resolved(TicketPriority.CRITICAL);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("[R-ESC] CRITICAL com approval APPROVED — close liberado 200")
        void criticalAllowedWithApproval() throws Exception {
            Ticket t = resolved(TicketPriority.CRITICAL);

            approvalRequestRepository.save(ApprovalRequest.builder()
                    .tenantId(tenant.getId())
                    .ticketId(t.getId())
                    .requesterId(customerUser.getId())
                    .status(ApprovalStatus.APPROVED)
                    .justification("Auto-test")
                    .build());

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("CLOSED")));
        }

        @Test
        @DisplayName("[P2] AGENT NÃO pode fechar — 403")
        void agentCannotClose() throws Exception {
            Ticket t = resolved(TicketPriority.LOW);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(agentUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("[R1] OPEN → CLOSED inválido — 400")
        void openToClosedInvalid() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("POST /reopen — reabrir ticket")
    class ReopenTicket {

        @Test
        @DisplayName("[R2] CLOSED → REOPENED — zera resolvedAt e closedAt")
        void closedToReopened() throws Exception {
            Ticket t = ticketRepository.save(Ticket.builder()
                    .tenantId(tenant.getId()).title("T").description("D")
                    .status(TicketStatus.CLOSED).priority(TicketPriority.LOW)
                    .customerId(customerUser.getId()).build());

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/reopen")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", "Voltou"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("REOPENED")));
        }

        @Test
        @DisplayName("[R1] RESOLVED → REOPENED inválido — apenas CLOSED pode reabrir")
        void resolvedCannotReopen() throws Exception {
            Ticket t = resolved(TicketPriority.LOW);
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/reopen")
                            .header("Authorization", tokenFor(adminUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", "Tentativa"))))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("[P1] CUSTOMER não reabre ticket alheio — 403")
        void customerBlockedFromOthers() throws Exception {
            Ticket t = ticketRepository.save(Ticket.builder()
                    .tenantId(tenant.getId()).title("T").description("D")
                    .status(TicketStatus.CLOSED).priority(TicketPriority.LOW)
                    .customerId(adminUser.getId()).build());

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/reopen")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("reason", "Tentativa"))))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Transições de status — fluxos completos")
    class StatusTransitions {

        @Test
        @DisplayName("[R1] Fluxo 1 completo: OPEN → IN_PROGRESS → RESOLVED → CLOSED")
        void flow1Complete() throws Exception {
            Ticket t = ticket(TicketStatus.OPEN, TicketPriority.HIGH, customerUser.getId());

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/assign")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(jsonPath("$.status", is("IN_PROGRESS")));

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/resolve")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("resolution", "OK"))))
                    .andExpect(jsonPath("$.status", is("RESOLVED")));

            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/close")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("CLOSED")));
        }

        @Test
        @DisplayName("[R1] CANCELLED pode vir de qualquer status ativo")
        void cancelFromAnyStatus() throws Exception {
            Ticket open = ticket(TicketStatus.OPEN, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + open.getId() + "/cancel")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("CANCELLED")));

            Ticket inProg = inProgress(TicketPriority.LOW);
            mockMvc.perform(post("/api/v1/tickets/" + inProg.getId() + "/cancel")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status", is("CANCELLED")));
        }
    }

    @Nested
    @DisplayName("POST+GET /messages — mensagens")
    class Messages {

        @Test
        @DisplayName("[R3+P2] AGENT envia — tipo AGENT")
        void agentSends() throws Exception {
            Ticket t = ticket(TicketStatus.IN_PROGRESS, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/messages")
                            .header("Authorization", tokenFor(agentUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("content", "Verificando"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type", is("AGENT")));
        }

        @Test
        @DisplayName("[R3+P1] CUSTOMER envia no próprio — tipo USER")
        void customerSendsOnOwn() throws Exception {
            Ticket t = ticket(TicketStatus.IN_PROGRESS, TicketPriority.LOW, customerUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/messages")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("content", "Aguardando"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.type", is("USER")));
        }

        @Test
        @DisplayName("[P1] CUSTOMER não envia em ticket alheio — 403")
        void customerBlockedFromOthers() throws Exception {
            Ticket t = ticket(TicketStatus.IN_PROGRESS, TicketPriority.LOW, adminUser.getId());
            mockMvc.perform(post("/api/v1/tickets/" + t.getId() + "/messages")
                            .header("Authorization", tokenFor(customerUser))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("content", "Tentativa"))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("Request sem token retorna 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/tickets"))
                .andExpect(status().isUnauthorized());
    }
}
