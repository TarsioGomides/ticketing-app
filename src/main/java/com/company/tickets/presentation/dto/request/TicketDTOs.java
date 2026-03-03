package com.company.tickets.presentation.dto.request;

import com.company.tickets.domain.enums.TicketPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class TicketDTOs {

    public record CreateTicketRequest(
        @NotBlank String title,
        @NotBlank String description,
        TicketPriority priority,
        Long categoryId
    ) {}

    public record UpdateTicketRequest(
        String title,
        String description,
        TicketPriority priority,
        Long categoryId
    ) {}

    public record AssignTicketRequest(
        Long agentId
    ) {}

    public record AddMessageRequest(
        @NotBlank String content
    ) {}

    public record ResolveTicketRequest(
        @NotBlank String resolution
    ) {}

    public record ReopenTicketRequest(
        String reason
    ) {}
}
