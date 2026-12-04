package com.quinnbank.core.auth.adapter.in.security;

import com.quinnbank.core.auth.adapter.in.dto.response.SessionErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import tools.jackson.databind.ObjectMapper;

public final class SessionErrorWriter {
    private final ObjectMapper json;

    public SessionErrorWriter(ObjectMapper json) {
        this.json = json;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, int status,
            String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        json.writeValue(response.getOutputStream(),
                new SessionErrorResponse(code, message, SessionRequestContext.correlationId(request)));
    }
}
