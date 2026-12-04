package com.quinnbank.core.auth.adapter.in;

import com.quinnbank.core.auth.adapter.in.command.CustomerSessionCommandController;
import com.quinnbank.core.auth.adapter.in.query.CustomerSessionQueryController;
import com.quinnbank.core.auth.adapter.out.configuration.CustomerSessionSecurityConfiguration;
import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import com.quinnbank.core.auth.application.SessionLoginRejectedException.Reason;
import com.quinnbank.core.auth.application.port.in.CustomerSessionUseCase;
import com.quinnbank.core.auth.application.result.AuthenticatedCustomer;
import jakarta.servlet.Filter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real MVC and Spring Security filters; only the application port is mocked. No security-test bypasses. */
class CustomerSessionHttpTest {
    private static final String ROOT = "/api/v1/auth/";
    private static final UUID PUBLIC_ID = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final String LOGIN = "{\"username\":\"synthetic.customer\",\"password\":\"local-only\"}";
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private CustomerSessionUseCase sessions;
    private ObjectMapper json;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().setActiveProfiles("session-auth");
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context, "server.address=127.0.0.1");
        context.register(WebConfiguration.class, CustomerSessionSecurityConfiguration.class,
                CustomerSessionCommandController.class, CustomerSessionQueryController.class, SessionExceptionHandler.class);
        context.refresh();
        sessions = context.getBean(CustomerSessionUseCase.class);
        json = context.getBean(ObjectMapper.class);
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        when(sessions.authenticate(any(), any())).thenReturn(new AuthenticatedCustomer(
                UUID.fromString("00000000-0000-0000-0000-000000000202"), PUBLIC_ID, 1, 0, Instant.now()));
        when(sessions.isCurrent(any())).thenReturn(true);
    }

    @AfterEach
    void closeContext() {
        if (context != null) context.close();
    }

    @Test
    void bootstrapIsPublicAndMeRequiresAuthentication() throws Exception {
        mvc.perform(read("csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isString())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        mvc.perform(read("me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        verifyNoInteractions(sessions);
    }

    @Test
    void missingAndInvalidCsrfNeverReachPasswordVerification() throws Exception {
        mvc.perform(write("login").content(LOGIN)).andExpect(status().isForbidden());
        var csrf = bootstrap(null);
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", "local-only-invalid")
                .content(LOGIN)).andExpect(status().isForbidden());
        verify(sessions, never()).authenticate(any(), any());
    }

    @Test
    void loginRotatesSessionAndCsrfAndLogoutRevokesIt() throws Exception {
        var before = bootstrap(null);
        String oldId = before.session().getId();
        var session = login(before);
        assertThat(!oldId.equals(session.getId())).isTrue();
        var security = (SecurityContext) session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(security.getAuthentication().getCredentials()).isNull();
        mvc.perform(read("me").session(session).param("publicUserId", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publicUserId").value(PUBLIC_ID.toString()))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(write("logout").session(session).header("X-CSRF-TOKEN", before.token()))
                .andExpect(status().isForbidden());
        var after = bootstrap(session);
        mvc.perform(write("logout").session(session).header("X-CSRF-TOKEN", after.token()))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        verify(sessions).recordLogout(eq(PUBLIC_ID), any());
        mvc.perform(read("me")).andExpect(status().isUnauthorized());
    }

    @Test
    void sessionCannotAccessBusinessEndpointsOrRegister() throws Exception {
        var session = login(bootstrap(null));
        mvc.perform(get("/api/v1/customers/00000000-0000-0000-0000-000000000203").session(session))
                .andExpect(status().isForbidden());
        var csrf = bootstrap(session);
        mvc.perform(write("register").session(session).header("X-CSRF-TOKEN", csrf.token()).content("{}"))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @EnumSource(Reason.class)
    void rejectedLoginDoesNotCreateAnAuthenticatedSession(Reason reason) throws Exception {
        when(sessions.authenticate(any(), any())).thenThrow(new SessionLoginRejectedException(reason));
        var csrf = bootstrap(null);
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token()).content(LOGIN))
                .andExpect(status().is(reason == Reason.INVALID_CREDENTIALS ? 401 : 403))
                .andExpect(jsonPath("$.code").value(reason.name()))
                .andExpect(jsonPath("$.correlationId").isString());
        mvc.perform(read("me").session(csrf.session())).andExpect(status().isUnauthorized());
    }

    @Test
    void malformedOrOversizedFieldsReturnSafeValidationErrors() throws Exception {
        var csrf = bootstrap(null);
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                .content("{\"username\":\"\",\"password\":\"local-only\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                .content("{\"username\":\"synthetic.customer\",\"password\":\"" + "x".repeat(1025) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token()).content("{"))
                .andExpect(status().isBadRequest());
        verify(sessions, never()).authenticate(any(), any());
    }

    @Test
    void missingLogoutCsrfPreservesTheAuthenticatedSession() throws Exception {
        var session = login(bootstrap(null));
        mvc.perform(write("logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(read("me").session(session)).andExpect(status().isOk());
        verify(sessions, never()).recordLogout(any(), any());
    }

    @Test
    void oversizedLoginBodyIsRejectedBeforePasswordVerification() throws Exception {
        var csrf = bootstrap(null);
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token())
                .content("{\"password\":\"" + "x".repeat(16 * 1024) + "\"}"))
                .andExpect(status().is(413)).andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"));
        verify(sessions, never()).authenticate(any(), any());
    }

    @Test
    void revokedIdentityInvalidatesSessionBeforeAuthorization() throws Exception {
        var session = login(bootstrap(null));
        when(sessions.isCurrent(any())).thenReturn(false);
        mvc.perform(read("me").session(session)).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
        verify(sessions).recordInvalidation(eq(PUBLIC_ID), any());
    }

    @Test
    void stateLookupOutageFailsClosed() throws Exception {
        var session = login(bootstrap(null));
        when(sessions.isCurrent(any())).thenThrow(new DataAccessResourceFailureException("synthetic outage"));
        mvc.perform(read("me").session(session)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH_UNAVAILABLE"));
    }

    @Test
    void logoutAuditFailureDoesNotReturnSuccessAndSessionIsAlreadyInvalid() throws Exception {
        var session = login(bootstrap(null));
        var csrf = bootstrap(session);
        doThrow(new DataAccessResourceFailureException("synthetic outage")).when(sessions).recordLogout(any(), any());
        mvc.perform(write("logout").session(session).header("X-CSRF-TOKEN", csrf.token()))
                .andExpect(status().isServiceUnavailable());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void passwordRequestsAreRateLimited() throws Exception {
        when(sessions.authenticate(any(), any())).thenThrow(new SessionLoginRejectedException(Reason.INVALID_CREDENTIALS));
        var csrf = bootstrap(null);
        for (int request = 0; request < 20; request++) {
            mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token()).content(LOGIN))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(write("login").session(csrf.session()).header("X-CSRF-TOKEN", csrf.token()).content(LOGIN))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"));
        verify(sessions, times(20)).authenticate(any(), any());
    }

    private Bootstrap bootstrap(MockHttpSession session) throws Exception {
        var request = read("csrf");
        if (session != null) request.session(session);
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        return new Bootstrap((MockHttpSession) result.getRequest().getSession(false),
                json.readTree(result.getResponse().getContentAsString()).get("token").asText());
    }

    private MockHttpSession login(Bootstrap csrf) throws Exception {
        return (MockHttpSession) mvc.perform(write("login").session(csrf.session())
                        .header("X-CSRF-TOKEN", csrf.token()).content(LOGIN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publicUserId").value(PUBLIC_ID.toString()))
                .andReturn().getRequest().getSession(false);
    }

    private MockHttpServletRequestBuilder read(String endpoint) {
        return get(ROOT + endpoint).servletPath(ROOT + endpoint);
    }

    private MockHttpServletRequestBuilder write(String endpoint) {
        return post(ROOT + endpoint).servletPath(ROOT + endpoint).contentType(MediaType.APPLICATION_JSON);
    }

    private record Bootstrap(MockHttpSession session, String token) {
        @Override public String toString() { return "Bootstrap[redacted]"; }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {
        @Bean CustomerSessionUseCase sessions() { return mock(CustomerSessionUseCase.class); }
        @Bean ObjectMapper json() { return JsonMapper.builder().findAndAddModules().build(); }
        @Bean Clock clock() { return Clock.fixed(Instant.parse("2026-12-04T09:00:00Z"), ZoneOffset.UTC); }
    }
}
