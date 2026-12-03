package com.quinnbank.core.auth.application.command;

public record LoginIdentityUserCommand(
    String username,
    String password
) {}
