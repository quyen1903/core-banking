package com.quinnbank.core.auth.adapter.in.query;

import com.quinnbank.core.auth.adapter.in.dto.response.CsrfResponse;
import com.quinnbank.core.auth.adapter.in.dto.response.CustomerSessionResponse;
import com.quinnbank.core.auth.adapter.in.security.CustomerSessionPrincipal;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("session-auth")
@RequestMapping("/api/v1/auth")
public class CustomerSessionQueryController {
    @GetMapping(path = "/csrf", produces = "application/json")
    public CsrfResponse csrf(CsrfToken csrf) {
        return new CsrfResponse(csrf.getHeaderName(), csrf.getToken());
    }

    @GetMapping(path = "/me", produces = "application/json")
    public CustomerSessionResponse me(@AuthenticationPrincipal CustomerSessionPrincipal customer) {
        return new CustomerSessionResponse(customer.publicUserId());
    }
}
