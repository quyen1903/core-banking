package com.quinnbank.core.auth.adapter.in.dto.request;

public record LoginUserRequest(
    String username, 
    String password
) {}
