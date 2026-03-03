package com.company.tickets.presentation.dto.request;

import com.company.tickets.domain.enums.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class UserDTOs {

    public record CreateUserRequest(
        @NotBlank String name,
        @NotBlank @Email String email,
        @NotBlank String password,
        String phone,
        String cpf,
        @NotNull Role role
    ) {}

    public record UpdateUserRequest(
        String name,
        String phone,
        Boolean active
    ) {}
}
