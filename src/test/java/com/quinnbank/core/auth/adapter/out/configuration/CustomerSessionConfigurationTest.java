package com.quinnbank.core.auth.adapter.out.configuration;

import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CustomerSessionConfigurationTest {
    @ParameterizedTest
    @ValueSource(strings = {"local", "dev", "test", "qa", "uat", "staging", "pre-prod", "prod"})
    void pilotCannotBeCombinedWithOpenLocalOrSharedProfiles(String otherProfile) {
        try (var context = context("127.0.0.1", "session-auth", otherProfile)) {
            assertThatThrownBy(context::refresh).hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasStackTraceContaining("isolated profile");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "::", "localhost"})
    void pilotRefusesNonLiteralLoopbackBinding(String address) {
        try (var context = context(address, "session-auth")) {
            assertThatThrownBy(context::refresh).hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasStackTraceContaining("loopback server.address");
        }
    }

    @Test
    void cookieRemainsSecureHttpOnlyHostOnlyAndSameSiteEvenBehindHttpLoopbackProxy() {
        var response = new MockHttpServletResponse();
        var serializer = new JdbcCustomerSessionConfiguration().cookieSerializer();
        serializer.writeCookieValue(new CookieSerializer.CookieValue(
                new MockHttpServletRequest(), response, "local-only-test-session"));
        String cookie = response.getHeader("Set-Cookie");
        assertThat(cookie != null && cookie.startsWith("SESSION=")).isTrue();
        assertThat(cookie.contains("Secure")).isTrue();
        assertThat(cookie.contains("HttpOnly")).isTrue();
        assertThat(cookie.contains("SameSite=Lax")).isTrue();
        assertThat(cookie.contains("Domain=")).isFalse();
    }

    private AnnotationConfigWebApplicationContext context(String address, String... profiles) {
        var context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().setActiveProfiles(profiles);
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context, "server.address=" + address);
        context.register(WebConfiguration.class, CustomerSessionSecurityConfiguration.class);
        return context;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {
        @Bean CustomerSessionUseCase sessions() { return mock(CustomerSessionUseCase.class); }
        @Bean Clock clock() { return Clock.systemUTC(); }
        @Bean ObjectMapper json() { return JsonMapper.builder().build(); }
    }
}
