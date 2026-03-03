package com.company.tickets.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ApprovalDTOs {

    public record CreateApprovalRequest(
        @NotNull Long ticketId,
        String justification
    ) {}

    public record ApproveRequest(
        @NotBlank String notes
    ) {}

    public record RejectRequest(
        @NotBlank String justification
    ) {}
}
