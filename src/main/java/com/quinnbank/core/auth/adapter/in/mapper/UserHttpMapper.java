package com.quinnbank.core.auth.adapter.in.mapper;

import com.quinnbank.core.auth.adapter.in.dto.request.LoginUserRequest;
import com.quinnbank.core.auth.adapter.in.dto.request.RegisterUserRequest;
import com.quinnbank.core.auth.adapter.in.dto.response.LoginUserResponse;
import com.quinnbank.core.auth.adapter.in.dto.response.RegisterUserResponse;
import com.quinnbank.core.auth.application.command.LoginIdentityUserCommand;
import com.quinnbank.core.auth.application.command.RegisterIdentityUserCommand;
import com.quinnbank.core.auth.application.result.LoginIdentityUserResult;
import com.quinnbank.core.auth.application.result.RegisterIdentityUserResult;
import com.quinnbank.core.auth.domain.enums.IdentityStatus;


public final class UserHttpMapper {
    private UserHttpMapper() {}
    
    public static RegisterIdentityUserCommand toRegisterCommand(RegisterUserRequest request) {
        return new RegisterIdentityUserCommand(
            request.username(),
            request.password(),
            request.ownerType(),
            request.ownerId()
        );
    }

    public static RegisterUserResponse toRegisterResponse(RegisterIdentityUserResult result) {
        return new RegisterUserResponse(
            result.publicUserId(),
            result.status()
        );
    }

    public static LoginIdentityUserCommand toLoginCommand(LoginUserRequest request) {
        return new LoginIdentityUserCommand(
            request.username(),
            request.password()
        );
    }

    public static LoginUserResponse toLoginResponse(LoginIdentityUserResult result) {
        return new LoginUserResponse(result.publicUserId(), IdentityStatus.valueOf(result.status()));
    }
}
