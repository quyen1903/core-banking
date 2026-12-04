package com.quinnbank.core.auth.adapter.in.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginUserRequest(
    @NotBlank @Size(max = 100) String username,
    @NotBlank @Size(max = 1024) String password
) {
    @Override
    public String toString() {
        return "LoginUserRequest[redacted]";
    }
}
