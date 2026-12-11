package com.quinnbank.core.auth.application.result;

//Sensitive information must never appear in the logs
public record SessionIdentity() {
    public String toString(){
        return "SessionIdentity[redacted]";
    }
}
