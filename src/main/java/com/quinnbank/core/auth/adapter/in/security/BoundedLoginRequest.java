package com.quinnbank.core.auth.adapter.in.security;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Enforces the JSON body limit for both Content-Length and streamed requests without caching credentials. */
final class BoundedLoginRequest extends HttpServletRequestWrapper {
    static final int MAX_BYTES = 16 * 1024;
    private final ServletInputStream input;

    BoundedLoginRequest(HttpServletRequest request) throws IOException {
        super(request);
        var delegate = request.getInputStream();
        input = new ServletInputStream() {
            private int consumed;

            private void count(int amount) throws IOException {
                if (amount > 0 && (consumed += amount) > MAX_BYTES) {
                    throw new IOException("Sign-in request exceeds the body limit.");
                }
            }

            @Override public int read() throws IOException {
                int value = delegate.read();
                count(value == -1 ? 0 : 1);
                return value;
            }

            @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                int amount = delegate.read(bytes, offset, Math.min(length, MAX_BYTES - consumed + 1));
                count(amount);
                return amount;
            }

            @Override public boolean isFinished() { return delegate.isFinished(); }
            @Override public boolean isReady() { return delegate.isReady(); }
            @Override public void setReadListener(ReadListener listener) { delegate.setReadListener(listener); }
        };
    }

    @Override public ServletInputStream getInputStream() { return input; }

    @Override public BufferedReader getReader() {
        return new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
    }
}
