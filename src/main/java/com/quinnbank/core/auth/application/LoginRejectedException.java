package com.quinnbank.core.auth.application;

public class LoginRejectedException extends RuntimeException{
    public enum Reason {
        INVALID_CREDENTIALS,
        PASSWORD_CHANGE_REQUIRED,
        MFA_REQUIRED
    }

    private final Reason reason;

    public LoginRejectedException(Reason reason){
        super("Sign-in could not be completed");
        this.reason = reason;
    }

    public Reason reason(){
        return reason;
    }
}
