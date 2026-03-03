package com.company.tickets.unit.service;

import com.company.tickets.domain.enums.TicketStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("TicketStatus — workflow transitions")
class TicketStatusTest {

    @ParameterizedTest(name = "{0} → {1} válido={2}")
    @CsvSource({

            "OPEN,        IN_PROGRESS, true",
            "IN_PROGRESS, RESOLVED,    true",
            "RESOLVED,    CLOSED,      true",

            "CLOSED,      REOPENED,    true",
            "REOPENED,    IN_PROGRESS, true",

            "OPEN,        CANCELLED,   true",
            "IN_PROGRESS, CANCELLED,   true",
            "RESOLVED,    CANCELLED,   true",
            "REOPENED,    CANCELLED,   true",

            "OPEN,        RESOLVED,    false",
            "OPEN,        CLOSED,      false",
            "IN_PROGRESS, CLOSED,      false",
            "IN_PROGRESS, OPEN,        false",

            "RESOLVED,    REOPENED,    false",
            "RESOLVED,    OPEN,        false",
            "RESOLVED,    IN_PROGRESS, false",

            "CLOSED,      OPEN,        false",
            "CLOSED,      IN_PROGRESS, false",
            "CLOSED,      RESOLVED,    false",

            "CANCELLED,   OPEN,        false",
            "CANCELLED,   IN_PROGRESS, false",
            "CANCELLED,   RESOLVED,    false",
            "CANCELLED,   CLOSED,      false",
            "CANCELLED,   REOPENED,    false",

            "REOPENED,    RESOLVED,    false",
            "REOPENED,    CLOSED,      false"
    })
    void shouldValidateTransitions(TicketStatus from, TicketStatus to, boolean expected) {
        assertThat(from.canTransitionTo(to)).isEqualTo(expected);
    }

    @Test
    @DisplayName("CANCELLED é terminal — sem transições de saída")
    void cancelledIsTerminal() {
        for (TicketStatus next : TicketStatus.values()) {
            assertThat(TicketStatus.CANCELLED.canTransitionTo(next)).isFalse();
        }
    }

    @Test
    @DisplayName("Fluxo 1 completo: OPEN → IN_PROGRESS → RESOLVED → CLOSED")
    void flow1Complete() {
        assertThat(TicketStatus.OPEN.canTransitionTo(TicketStatus.IN_PROGRESS)).isTrue();
        assertThat(TicketStatus.IN_PROGRESS.canTransitionTo(TicketStatus.RESOLVED)).isTrue();
        assertThat(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.CLOSED)).isTrue();
    }

    @Test
    @DisplayName("Fluxo 2 completo: CLOSED → REOPENED → IN_PROGRESS")
    void flow2Complete() {
        assertThat(TicketStatus.CLOSED.canTransitionTo(TicketStatus.REOPENED)).isTrue();
        assertThat(TicketStatus.REOPENED.canTransitionTo(TicketStatus.IN_PROGRESS)).isTrue();
    }

    @Test
    @DisplayName("RESOLVED não pode reabrir diretamente — somente CLOSED pode ir para REOPENED")
    void resolvedCannotReopen() {
        assertThat(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.REOPENED)).isFalse();
        assertThat(TicketStatus.CLOSED.canTransitionTo(TicketStatus.REOPENED)).isTrue();
    }
}
