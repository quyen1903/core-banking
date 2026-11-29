package com.quinnbank.core.auth.adapter.out.configuration;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class LoginLockoutPropertiesTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(BindingConfiguration.class);

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(LoginLockoutProperties.class)
    static class BindingConfiguration {}

    @Test
    void bindsWindowAndLockDurationIndependently() {
        runner.withPropertyValues("quinnbank.auth.login.failure-window=10m",
                "quinnbank.auth.login.lock-duration=30m").run(context -> {
            var properties = context.getBean(LoginLockoutProperties.class);
            assertThat(properties.failureWindow()).isEqualTo(Duration.ofMinutes(10));
            assertThat(properties.lockDuration()).isEqualTo(Duration.ofMinutes(30));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"failure-window", "lock-duration"})
    void rejectsMissingOrNonPositiveDurations(String key) {
        String otherKey = key.equals("failure-window") ? "lock-duration" : "failure-window";
        var configured = runner.withPropertyValues("quinnbank.auth.login." + otherKey + "=10m");
        String expected = "quinnbank.auth.login." + key + " must be positive";

        configured.run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(expected));
        for (String invalid : new String[]{"0s", "-1s"}) {
            configured.withPropertyValues("quinnbank.auth.login." + key + "=" + invalid)
                    .run(context -> assertThat(context.getStartupFailure()).hasRootCauseMessage(expected));
        }
    }
}
