package com.quinnbank.core.auth.adapter.in.dto.response;

public record CsrfResponse(String headerName, String token) {
    @Override
    public String toString() {
        return "CsrfResponse[redacted]";
    }
}
