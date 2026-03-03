package com.company.tickets.domain.enums;

import java.util.Set;
import java.util.Map;

public enum TicketStatus {
    OPEN,
    IN_PROGRESS,
    RESOLVED,
    CLOSED,
    CANCELLED,
    REOPENED;

    private static final Map<TicketStatus, Set<TicketStatus>> VALID_TRANSITIONS = Map.of(
            OPEN,        Set.of(IN_PROGRESS, CANCELLED),
            IN_PROGRESS, Set.of(RESOLVED, CANCELLED),
            RESOLVED,    Set.of(CLOSED, CANCELLED),
            CLOSED,      Set.of(REOPENED),
            CANCELLED,   Set.of(),
            REOPENED,    Set.of(IN_PROGRESS, CANCELLED)
    );

    public boolean canTransitionTo(TicketStatus next) {
        return VALID_TRANSITIONS.getOrDefault(this, Set.of()).contains(next);
    }
}
