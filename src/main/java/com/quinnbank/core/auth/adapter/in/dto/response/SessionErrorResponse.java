package com.quinnbank.core.auth.adapter.in.dto.response;

import java.util.UUID;

public record SessionErrorResponse(String code, String message, UUID correlationId) {
}
