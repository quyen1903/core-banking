package com.quinnbank.core.auth.adapter.in;

import com.quinnbank.core.auth.adapter.in.command.CustomerSessionCommandController;
import com.quinnbank.core.auth.adapter.in.query.CustomerSessionQueryController;
import com.quinnbank.core.auth.adapter.in.dto.response.SessionErrorResponse;
import com.quinnbank.core.auth.adapter.in.security.SessionRequestContext;
import com.quinnbank.core.auth.application.IdentityLoginStateConflictException;
import com.quinnbank.core.auth.application.SessionLoginRejectedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Profile("session-auth")
@RestControllerAdvice(assignableTypes = {CustomerSessionCommandController.class, CustomerSessionQueryController.class})
public class SessionExceptionHandler {
    @ExceptionHandler(SessionLoginRejectedException.class)
    ResponseEntity<SessionErrorResponse> rejected(SessionLoginRejectedException failure, HttpServletRequest request) {
        int status = failure.reason() == SessionLoginRejectedException.Reason.INVALID_CREDENTIALS ? 401 : 403;
        return error(status, failure.reason().name(), "Sign-in could not be completed.", request);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<SessionErrorResponse> invalidRequest(HttpServletRequest request) {
        return error(400, "INVALID_REQUEST", "Check the sign-in details and try again.", request);
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, IdentityLoginStateConflictException.class})
    ResponseEntity<SessionErrorResponse> unavailable(HttpServletRequest request) {
        return error(503, "AUTH_UNAVAILABLE", "Sign-in service is unavailable.", request);
    }

    private ResponseEntity<SessionErrorResponse> error(int status, String code, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(
                new SessionErrorResponse(code, message, SessionRequestContext.correlationId(request)));
    }
}
