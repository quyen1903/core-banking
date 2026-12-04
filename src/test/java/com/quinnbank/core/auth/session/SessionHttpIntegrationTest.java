package com.quinnbank.core.auth.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;
import com.quinnbank.core.auth.application.command.RegisterIdentityUserCommand;
import com.quinnbank.core.auth.application.port.in.CommandAuthUseCase;
import com.quinnbank.core.auth.domain.enums.IdentityOwnerType;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("session-auth")
@EnabledIfEnvironmentVariable(named = "SESSION_TEST_DB_PORT", matches = "[0-9]{1,5}")
class SessionHttpIntegrationTest {
    private static final String SCHEMA = "session_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final String PASSWORD = "synthetic-only-session-test";
    private final HttpClient http = HttpClient.newHttpClient(); // Cookies are supplied explicitly, one request at a time.
    private final JsonMapper json = JsonMapper.builder().build();

    @DynamicPropertySource
    static void testDatabase(DynamicPropertyRegistry properties) {
        int port = Integer.parseInt(System.getenv("SESSION_TEST_DB_PORT"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid disposable database port");
        properties.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + port + "/session_http_test?currentSchema=" + SCHEMA);
        properties.add("spring.datasource.username", () -> "session_test");
        properties.add("spring.datasource.password", () -> "local-only");
        properties.add("spring.flyway.schemas", () -> SCHEMA);
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "update");
    }

    @Value("${local.server.port}") int port;
    @Autowired CommandAuthUseCase auth;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean Clock clock;

    @BeforeEach
    void systemTime() { when(clock.instant()).thenAnswer(call -> Instant.now()); }

    record User(String name, UUID id) {}
    record Browser(String cookie, String header, String csrf) {}

    @Test
    void anonymousCookieRotatesOnLoginAndIsRevokedOnLogout() throws Exception {
        var user = user(IdentityOwnerType.CUSTOMER, true);
        var anonymous = browser(null);
        assertThat(call("GET", "/me", null, null, null).statusCode()).isEqualTo(401);
        assertThat(call("POST", "/login", anonymous.cookie(), null, body(user, PASSWORD)).statusCode()).isEqualTo(403);

        var login = call("POST", "/login", anonymous.cookie(), anonymous, body(user, PASSWORD));
        assertThat(login.statusCode()).isEqualTo(200);
        var cookieHeader = login.headers().firstValue("set-cookie").orElseThrow();
        assertThat(cookieHeader).contains("HttpOnly", "Secure", "SameSite=Lax");
        var current = cookieHeader.split(";", 2)[0];
        assertThat(current.equals(anonymous.cookie())).isFalse();
        assertThat(call("GET", "/me", anonymous.cookie(), null, null).statusCode()).isEqualTo(401);
        var me = call("GET", "/me", current, null, null);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(json.readTree(me.body()).path("publicUserId").asString()).isEqualTo(user.id().toString());
        assertThat(call("POST", "/logout", current, anonymous, null).statusCode()).isEqualTo(403);
        assertThat(call("GET", "/../customers/" + UUID.randomUUID(), current, null, null).statusCode()).isEqualTo(403);
        var refreshed = browser(current);
        assertThat(call("POST", "/logout", current, refreshed, null).statusCode()).isEqualTo(204);
        assertThat(call("GET", "/me", current, null, null).statusCode()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select count(*) from spring_session where principal_name=?", Integer.class, user.id().toString())).isZero();
        assertThat(jdbc.queryForList("select action from audit_event where actor_id=?", String.class, user.id().toString()))
            .containsExactlyInAnyOrder("PASSWORD_AUTHENTICATED", "LOGOUT");
    }

    @Test
    void onlyEligibleIdentitiesCanReceiveASession() throws Exception {
        var customer = user(IdentityOwnerType.CUSTOMER, true);
        var pending = user(IdentityOwnerType.CUSTOMER, false);
        var staff = user(IdentityOwnerType.STAFF, true);
        var change = user(IdentityOwnerType.CUSTOMER, true);
        jdbc.update("update identity_credential set must_change_password=true where user_id=(select id from identity_user where public_id=?)", change.id());
        rejected(customer, "wrong-synthetic-password", 401, "LOGIN_REJECTED");
        rejected(pending, PASSWORD, 401, "LOGIN_REJECTED");
        rejected(staff, PASSWORD, 403, "MFA_REQUIRED");
        rejected(change, PASSWORD, 403, "PASSWORD_CHANGE_REQUIRED");
        assertThat(jdbc.queryForObject("select failed_attempts from identity_login_state where user_id=(select id from identity_user where public_id=?)",
            Integer.class, customer.id())).isOne();
    }

    @Test
    void changingSecurityVersionRevokesAnAlreadyIssuedCookie() throws Exception {
        var user = user(IdentityOwnerType.CUSTOMER, true);
        var b = browser(null);
        var login = call("POST", "/login", b.cookie(), b, body(user, PASSWORD));
        assertThat(login.statusCode()).isEqualTo(200);
        var cookie = login.headers().firstValue("set-cookie").orElseThrow().split(";", 2)[0];
        jdbc.update("update identity_user set security_version=security_version+1 where public_id=?", user.id());
        assertThat(call("GET", "/me", cookie, null, null).statusCode()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select count(*) from spring_session where principal_name=?", Integer.class, user.id().toString())).isZero();
    }

    @Test
    void failureToAuditSuccessfulLoginRollsBackAndDoesNotGrantAccess() throws Exception {
        var user = user(IdentityOwnerType.CUSTOMER, true);
        var b = browser(null);
        // UUID is generated above; this constraint applies only to this fixture in the isolated schema.
        jdbc.execute("alter table audit_event add constraint reject_test_login check (action <> 'PASSWORD_AUTHENTICATED' or actor_id <> '" + user.id() + "')");
        var login = call("POST", "/login", b.cookie(), b, body(user, PASSWORD));
        assertThat(login.statusCode()).isEqualTo(503);
        assertThat(call("GET", "/me", b.cookie(), null, null).statusCode()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select last_authenticated_at is null from identity_login_state where user_id=(select id from identity_user where public_id=?)",
            Boolean.class, user.id())).isTrue();
    }

    @Test
    void idleAndAbsoluteTimeoutsAreEnforcedOnTheServer() throws Exception {
        var idle = user(IdentityOwnerType.CUSTOMER, true);
        var cookie = loginCookie(idle);
        jdbc.update("update spring_session set last_access_time=last_access_time-960000, expiry_time=expiry_time-960000 where principal_name=?", idle.id().toString());
        assertThat(call("GET", "/me", cookie, null, null).statusCode()).isEqualTo(401);

        var absolute = user(IdentityOwnerType.CUSTOMER, true);
        cookie = loginCookie(absolute);
        when(clock.instant()).thenReturn(Instant.now().plusSeconds(8 * 3600 + 1));
        assertThat(call("GET", "/me", cookie, null, null).statusCode()).isEqualTo(401);
    }

    private String loginCookie(User user) throws Exception {
        var b = browser(null);
        var login = call("POST", "/login", b.cookie(), b, body(user, PASSWORD));
        assertThat(login.statusCode()).isEqualTo(200);
        return login.headers().firstValue("set-cookie").orElseThrow().split(";", 2)[0];
    }

    private User user(IdentityOwnerType type, boolean active) {
        var name = "synthetic." + UUID.randomUUID();
        var id = auth.register(new RegisterIdentityUserCommand(name, PASSWORD, type, UUID.randomUUID())).publicUserId();
        if (active) jdbc.update("update identity_user set status='ACTIVE' where public_id=?", id);
        return new User(name, id);
    }

    private void rejected(User user, String password, int status, String code) throws Exception {
        var b = browser(null);
        var response = call("POST", "/login", b.cookie(), b, body(user, password));
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(json.readTree(response.body()).path("code").asString()).isEqualTo(code);
        assertThat(call("GET", "/me", b.cookie(), null, null).statusCode()).isEqualTo(401);
    }

    private String body(User user, String password) {
        return json.writeValueAsString(java.util.Map.of("username", user.name(), "password", password));
    }

    private Browser browser(String current) throws Exception {
        var response = call("GET", "/csrf", current, null, null);
        assertThat(response.statusCode()).isEqualTo(200);
        var token = json.readTree(response.body());
        var cookie = current != null ? current : response.headers().firstValue("set-cookie").orElseThrow().split(";", 2)[0];
        return new Browser(cookie, token.path("headerName").asString(), token.path("token").asString());
    }

    private HttpResponse<String> call(String method, String path, String cookie, Browser token, String body) throws Exception {
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/auth" + path).normalize();
        var req = HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(15));
        if (cookie != null) req.header("Cookie", cookie);
        if (token != null) req.header(token.header(), token.csrf());
        if (body != null) req.header("Content-Type", "application/json");
        return http.send(req.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }
}
