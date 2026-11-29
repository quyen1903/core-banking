package com.quinnbank.core.auth.adapter.out.configuration;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("quinnbank.auth.login")
public record LoginLockoutProperties(Duration failureWindow, Duration lockDuration) {
    public LoginLockoutProperties {
        if (failureWindow == null || !failureWindow.isPositive()) {
            throw new IllegalArgumentException("quinnbank.auth.login.failure-window must be positive");
        }
        if (lockDuration == null || !lockDuration.isPositive()) {
            throw new IllegalArgumentException("quinnbank.auth.login.lock-duration must be positive");
        }
    }
}
