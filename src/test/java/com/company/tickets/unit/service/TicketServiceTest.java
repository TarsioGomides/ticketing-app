package com.company.tickets.unit.service;

import com.company.tickets.application.async.TicketProcessingService;
import com.company.tickets.application.service.NotificationService;
import com.company.tickets.application.service.TicketService;
import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.*;
import com.company.tickets.domain.repository.*;
import com.company.tickets.domain.enums.ApprovalStatus;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.TicketDTOs.*;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ForbiddenException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("TicketService")
class TicketServiceTest {

    @Mock TicketRepository ticketRepository;
    @Mock TicketMessageRepository messageRepository;
    @Mock UserRepository userRepository;
    @Mock CategoryRepository categoryRepository;
    @Mock ApprovalRequestRepository approvalRequestRepository;
    @Mock TicketProcessingService processingService;
    @Mock NotificationService notificationService;
    @InjectMocks TicketService ticketService;

    static final Long TENANT_ID    = 1L;
    static final Long CUSTOMER_ID  = 10L;
    static final Long OTHER_ID     = 99L;
    static final Long AGENT_ID     = 20L;
    static final Long ADMIN_ID     = 5L;

    @BeforeEach void setUp()    { TenantContext.setCurrentTenant(TENANT_ID); TenantContext.setCurrentUser(CUSTOMER_ID); }
    @AfterEach  void tearDown() { TenantContext.clear(); }

    private Ticket ticketWithStatus(TicketStatus status) {
        return Ticket.builder()
                .id(1L).tenantId(TENANT_ID).title("T").description("D")
                .status(status).priority(TicketPriority.MEDIUM)
                .customerId(CUSTOMER_ID).build();
    }

    private Ticket ticketOwnedByOther(TicketStatus status) {
        return Ticket.builder()
                .id(2L).tenantId(TENANT_ID).title("T2").description("D2")
                .status(status).priority(TicketPriority.LOW)
                .customerId(OTHER_ID).build();
    }

    @Test
    @DisplayName("create — dispara processamento assíncrono após salvar")
    void createTriggersAsync() {
        when(ticketRepository.save(any())).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(42L);
            return t;
        });
        when(processingService.processNewTicketAsync(anyLong(), anyLong()))
                .thenReturn(CompletableFuture.completedFuture(null));

        ticketService.create(new CreateTicketRequest("Title", "Desc", TicketPriority.HIGH, null), CUSTOMER_ID);

        verify(processingService).processNewTicketAsync(42L, TENANT_ID);
    }

    @Test
    @DisplayName("create — status inicial sempre OPEN")
    void createDefaultStatusOpen() {
        when(ticketRepository.save(any())).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            t.setId(1L);
            return t;
        });
        when(processingService.processNewTicketAsync(anyLong(), anyLong()))
                .thenReturn(CompletableFuture.completedFuture(null));

        var result = ticketService.create(
                new CreateTicketRequest("T", "D", null, null), CUSTOMER_ID);

        assertThat(result.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(result.priority()).isEqualTo(TicketPriority.MEDIUM);
    }

    @Test
    @DisplayName("resolve — IN_PROGRESS → RESOLVED com resolvedAt preenchido")
    void resolveInProgress() {
        Ticket ticket = ticketWithStatus(TicketStatus.IN_PROGRESS);
        when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = ticketService.resolve(1L, new ResolveTicketRequest("Fixed!"), AGENT_ID);

        assertThat(result.status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(result.resolvedAt()).isNotNull();
    }

    @Test
    @DisplayName("resolve — OPEN → RESOLVED deve lançar BusinessException (transição inválida)")
    void cannotResolveOpen() {
        Ticket ticket = ticketWithStatus(TicketStatus.OPEN);
        when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.resolve(1L, new ResolveTicketRequest("Fixed"), AGENT_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Cannot transition from OPEN to RESOLVED");
    }

    @Test
    @DisplayName("reopen — CLOSED → REOPENED zera resolvedAt e closedAt")
    void reopenClearsTimestamps() {
        Ticket ticket = ticketWithStatus(TicketStatus.CLOSED);
        when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = ticketService.reopen(1L, new ReopenTicketRequest("Need more work"),
                CUSTOMER_ID, Role.CUSTOMER);

        assertThat(result.status()).isEqualTo(TicketStatus.REOPENED);
        assertThat(result.resolvedAt()).isNull();
        assertThat(result.closedAt()).isNull();
    }

    @Test
    @DisplayName("cancel — CLOSED → CANCELLED deve lançar BusinessException (transição inválida)")
    void cannotCancelClosed() {
        Ticket ticket = ticketWithStatus(TicketStatus.CLOSED);
        when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> ticketService.cancel(1L, CUSTOMER_ID, Role.CUSTOMER))
                .isInstanceOf(BusinessException.class);
    }

    @Nested
    @DisplayName("Gap 1 — findById: CUSTOMER só vê o próprio ticket")
    class FindByIdOwnership {

        @Test
        @DisplayName("CUSTOMER vê o próprio ticket — OK")
        void customerSeesOwnTicket() {
            Ticket ticket = ticketWithStatus(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));

            var result = ticketService.findById(1L, CUSTOMER_ID, Role.CUSTOMER);

            assertThat(result.id()).isEqualTo(1L);
        }

        @Test
        @DisplayName("CUSTOMER tenta ver ticket alheio — ForbiddenException")
        void customerCannotSeeOtherTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() -> ticketService.findById(2L, CUSTOMER_ID, Role.CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("ADMIN vê ticket de qualquer customer — OK")
        void adminSeesAnyTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            var result = ticketService.findById(2L, 5L, Role.ADMIN);

            assertThat(result.id()).isEqualTo(2L);
        }

        @Test
        @DisplayName("AGENT vê qualquer ticket do tenant — OK")
        void agentSeesAnyTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            var result = ticketService.findById(2L, AGENT_ID, Role.AGENT);

            assertThat(result.id()).isEqualTo(2L);
        }
    }

    @Nested
    @DisplayName("Gap 2 — reopen/cancel: CUSTOMER só age no próprio ticket")
    class ReopenCancelOwnership {

        @Test
        @DisplayName("CUSTOMER reabre ticket alheio — ForbiddenException")
        void customerCannotReopenOthersTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.CLOSED);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() ->
                    ticketService.reopen(2L, new ReopenTicketRequest("Tentativa"), CUSTOMER_ID, Role.CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("CUSTOMER cancela ticket alheio — ForbiddenException")
        void customerCannotCancelOthersTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() ->
                    ticketService.cancel(2L, CUSTOMER_ID, Role.CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("CUSTOMER reabre o próprio ticket CLOSED — OK")
        void customerReopensOwnTicket() {
            Ticket ticket = ticketWithStatus(TicketStatus.CLOSED);
            when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.reopen(1L, new ReopenTicketRequest("Voltou"), CUSTOMER_ID, Role.CUSTOMER);

            assertThat(result.status()).isEqualTo(TicketStatus.REOPENED);
        }

        @Test
        @DisplayName("CUSTOMER cancela o próprio ticket OPEN — OK")
        void customerCancelsOwnTicket() {
            Ticket ticket = ticketWithStatus(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.cancel(1L, CUSTOMER_ID, Role.CUSTOMER);

            assertThat(result.status()).isEqualTo(TicketStatus.CANCELLED);
        }

        @Test
        @DisplayName("ADMIN cancela ticket de outro customer — OK (sem restrição de ownership)")
        void adminCancelsAnyTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.OPEN);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.cancel(2L, 5L, Role.ADMIN);

            assertThat(result.status()).isEqualTo(TicketStatus.CANCELLED);
        }
    }

    @Nested
    @DisplayName("Gap 3 — messages: CUSTOMER só acessa mensagens do próprio ticket")
    class MessagesOwnership {

        @Test
        @DisplayName("CUSTOMER envia mensagem em ticket alheio — ForbiddenException")
        void customerCannotMessageOthersTicket() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.IN_PROGRESS);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() ->
                    ticketService.addMessage(2L, new AddMessageRequest("Oi"), CUSTOMER_ID, Role.CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("CUSTOMER envia mensagem no próprio ticket — OK")
        void customerMessagesOwnTicket() {
            Ticket ticket = ticketWithStatus(TicketStatus.IN_PROGRESS);
            when(ticketRepository.findByIdAndTenantId(1L, TENANT_ID)).thenReturn(Optional.of(ticket));
            when(messageRepository.save(any())).thenAnswer(inv -> {
                var m = inv.getArgument(0);
                ((com.company.tickets.domain.entity.TicketMessage) m)
                        .setId(5L);
                return m;
            });

            var result = ticketService.addMessage(1L, new AddMessageRequest("Minha mensagem"),
                    CUSTOMER_ID, Role.CUSTOMER);

            assertThat(result.type()).isEqualTo(MessageType.USER);
        }

        @Test
        @DisplayName("CUSTOMER tenta ver mensagens de ticket alheio — ForbiddenException")
        void customerCannotReadOthersMessages() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.IN_PROGRESS);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));

            assertThatThrownBy(() ->
                    ticketService.getMessages(2L, CUSTOMER_ID, Role.CUSTOMER))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        @DisplayName("AGENT envia mensagem em qualquer ticket — OK, tipo AGENT")
        void agentMessageTypeIsAgent() {
            Ticket ticket = ticketOwnedByOther(TicketStatus.IN_PROGRESS);
            when(ticketRepository.findByIdAndTenantId(2L, TENANT_ID)).thenReturn(Optional.of(ticket));
            when(messageRepository.save(any())).thenAnswer(inv -> {
                var m = inv.getArgument(0);
                ((com.company.tickets.domain.entity.TicketMessage) m).setId(6L);
                return m;
            });

            var result = ticketService.addMessage(2L, new AddMessageRequest("Verificando"),
                    AGENT_ID, Role.AGENT);

            assertThat(result.type()).isEqualTo(MessageType.AGENT);
        }
    }

    @Nested
    @DisplayName("Gap 4 — TicketPriority: ordem numérica de criticidade")
    class PriorityOrdering {

        @Test
        @DisplayName("CRITICAL tem maior order que HIGH")
        void criticalHigherThanHigh() {
            assertThat(TicketPriority.CRITICAL.getOrder())
                    .isGreaterThan(TicketPriority.HIGH.getOrder());
        }

        @Test
        @DisplayName("HIGH tem maior order que MEDIUM")
        void highHigherThanMedium() {
            assertThat(TicketPriority.HIGH.getOrder())
                    .isGreaterThan(TicketPriority.MEDIUM.getOrder());
        }

        @Test
        @DisplayName("MEDIUM tem maior order que LOW")
        void mediumHigherThanLow() {
            assertThat(TicketPriority.MEDIUM.getOrder())
                    .isGreaterThan(TicketPriority.LOW.getOrder());
        }

        @Test
        @DisplayName("ordem decrescente: CRITICAL > HIGH > MEDIUM > LOW")
        void fullOrderChain() {
            assertThat(TicketPriority.CRITICAL.getOrder()).isEqualTo(4);
            assertThat(TicketPriority.HIGH.getOrder()).isEqualTo(3);
            assertThat(TicketPriority.MEDIUM.getOrder()).isEqualTo(2);
            assertThat(TicketPriority.LOW.getOrder()).isEqualTo(1);
        }

        @ParameterizedTest(name = "{0} deve ter order > 0")
        @EnumSource(TicketPriority.class)
        @DisplayName("todos os valores de TicketPriority têm order positivo")
        void allPrioritiesHavePositiveOrder(TicketPriority priority) {
            assertThat(priority.getOrder()).isPositive();
        }
    }

    @Nested
    @DisplayName("Aprovação CRITICAL — guarda em close()")
    class CriticalApprovalCloseGuard {

        private Ticket resolvedCritical() {
            return Ticket.builder()
                    .id(10L).tenantId(TENANT_ID).title("CRÍTICO").description("D")
                    .status(TicketStatus.RESOLVED).priority(TicketPriority.CRITICAL)
                    .customerId(CUSTOMER_ID).agentId(AGENT_ID).build();
        }

        private Ticket openCritical() {
            return Ticket.builder()
                    .id(10L).tenantId(TENANT_ID).title("CRÍTICO").description("D")
                    .status(TicketStatus.OPEN).priority(TicketPriority.CRITICAL)
                    .customerId(CUSTOMER_ID).build();
        }

        @Test
        @DisplayName("close() em CRITICAL sem ApprovalRequest APPROVED — BusinessException")
        void closeBlockedWithoutApproval() {
            when(ticketRepository.findByIdAndTenantId(10L, TENANT_ID))
                    .thenReturn(Optional.of(resolvedCritical()));
            when(approvalRequestRepository.existsByTicketIdAndStatus(10L, ApprovalStatus.APPROVED))
                    .thenReturn(false);

            assertThatThrownBy(() -> ticketService.close(10L, ADMIN_ID))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("MANAGER approval is required");
        }

        @Test
        @DisplayName("close() em CRITICAL com ApprovalRequest APPROVED — OK")
        void closeAllowedWithApproval() {
            when(ticketRepository.findByIdAndTenantId(10L, TENANT_ID))
                    .thenReturn(Optional.of(resolvedCritical()));
            when(approvalRequestRepository.existsByTicketIdAndStatus(10L, ApprovalStatus.APPROVED))
                    .thenReturn(true);
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.close(10L, ADMIN_ID);
            assertThat(result.status()).isEqualTo(TicketStatus.CLOSED);
        }

        @Test
        @DisplayName("close() em ticket HIGH sem approval — OK (guarda só para CRITICAL)")
        void closeAllowedForHighWithoutApproval() {
            Ticket high = Ticket.builder()
                    .id(11L).tenantId(TENANT_ID).title("H").description("D")
                    .status(TicketStatus.RESOLVED).priority(TicketPriority.HIGH)
                    .customerId(CUSTOMER_ID).build();
            when(ticketRepository.findByIdAndTenantId(11L, TENANT_ID)).thenReturn(Optional.of(high));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.close(11L, ADMIN_ID);
            assertThat(result.status()).isEqualTo(TicketStatus.CLOSED);

            verify(approvalRequestRepository, never())
                    .existsByTicketIdAndStatus(any(), any());
        }

        @Test
        @DisplayName("assign() em CRITICAL com approval PENDING — deve ser PERMITIDO")
        void assignFreeForCritical() {
            when(ticketRepository.findByIdAndTenantId(10L, TENANT_ID))
                    .thenReturn(Optional.of(openCritical()));
            when(userRepository.findByIdAndTenantIdAndDeletedFalse(AGENT_ID, TENANT_ID))
                    .thenReturn(Optional.of(
                            com.company.tickets.domain.entity.User.builder()
                                    .id(AGENT_ID).role(Role.AGENT).build()));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.assign(10L, new AssignTicketRequest(null), AGENT_ID, Role.AGENT);
            assertThat(result.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        }

        @Test
        @DisplayName("resolve() em CRITICAL sem approval — deve ser PERMITIDO")
        void resolveFreeForCritical() {
            Ticket inProgress = Ticket.builder()
                    .id(10L).tenantId(TENANT_ID).title("CRÍTICO").description("D")
                    .status(TicketStatus.IN_PROGRESS).priority(TicketPriority.CRITICAL)
                    .customerId(CUSTOMER_ID).agentId(AGENT_ID).build();
            when(ticketRepository.findByIdAndTenantId(10L, TENANT_ID))
                    .thenReturn(Optional.of(inProgress));
            when(ticketRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            var result = ticketService.resolve(10L, new ResolveTicketRequest("Resolvido"), AGENT_ID);
            assertThat(result.status()).isEqualTo(TicketStatus.RESOLVED);
        }
    }
}
