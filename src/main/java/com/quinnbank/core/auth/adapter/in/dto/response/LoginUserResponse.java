package com.quinnbank.core.auth.adapter.in.dto.response;

import java.util.UUID;

import com.quinnbank.core.auth.domain.enums.IdentityStatus;

public record LoginUserResponse(
    UUID publicUserId,
    IdentityStatus status
) {}
