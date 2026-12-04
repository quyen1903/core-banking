package com.quinnbank.core.auth.adapter.out.configuration;

import java.time.Duration;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession;
import org.springframework.session.config.SessionRepositoryCustomizer;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

@Configuration(proxyBeanMethods = false)
@Profile("session-auth")
@EnableJdbcHttpSession(tableName = "quinnbank_session.SPRING_SESSION")
public class JdbcCustomerSessionConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    SessionRepositoryCustomizer<JdbcIndexedSessionRepository> sessionRepositorySettings() {
        // The imported JDBC configuration consumes this bean before starting the repository/cleanup task.
        return repository -> repository.setDefaultMaxInactiveInterval(Duration.ofMinutes(15));
    }

    @Bean
    CookieSerializer cookieSerializer() {
        var cookies = new DefaultCookieSerializer();
        cookies.setCookieName("SESSION");
        cookies.setCookiePath("/");
        cookies.setUseHttpOnlyCookie(true);
        cookies.setUseSecureCookie(true);
        cookies.setSameSite("Lax");
        return cookies;
    }
}
