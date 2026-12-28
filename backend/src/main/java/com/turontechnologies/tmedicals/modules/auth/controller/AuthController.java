package com.turontechnologies.tmedicals.modules.auth.controller;

import com.turontechnologies.tmedicals.common.api.ApiResponse;
import com.turontechnologies.tmedicals.common.exception.UnauthorizedException;
import com.turontechnologies.tmedicals.modules.auth.dto.ForgotPasswordRequest;
import com.turontechnologies.tmedicals.modules.auth.dto.LoginRequest;
import com.turontechnologies.tmedicals.modules.auth.dto.LoginResponse;
import com.turontechnologies.tmedicals.modules.auth.dto.RefreshRequest;
import com.turontechnologies.tmedicals.modules.auth.dto.SetPasswordRequest;
import com.turontechnologies.tmedicals.modules.auth.dto.TokenPair;
import com.turontechnologies.tmedicals.modules.auth.service.AuthService;
import com.turontechnologies.tmedicals.modules.auth.service.SessionService;
import com.turontechnologies.tmedicals.modules.auth.service.SignInLimiter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth")
@RestController
@RequestMapping("${app.api.base-path}/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;
    private final SessionService sessions;
    private final SignInLimiter limiter;

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        String address = request.getRemoteAddr();
        limiter.checkLogin(body.email(), address);
        LoginResponse response;
        try {
            response = auth.login(body.email(), body.password());
        } catch (UnauthorizedException wrongPassword) {
            limiter.loginFailed(body.email(), address);
            throw wrongPassword;
        }
        limiter.loginSucceeded(body.email());
        return ApiResponse.ok(response);
    }

    @PostMapping("/refresh")
    public ApiResponse<TokenPair> refresh(@Valid @RequestBody RefreshRequest body) {
        return ApiResponse.ok(sessions.refresh(body.refreshToken()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        auth.logout();
        return ApiResponse.ok(null);
    }

    @GetMapping("/me")
    public ApiResponse<Object> me() {
        return ApiResponse.ok(auth.me());
    }

    @PostMapping("/accept-invite")
    public ApiResponse<Void> acceptInvite(@Valid @RequestBody SetPasswordRequest body) {
        auth.acceptInvite(body.token(), body.password());
        return ApiResponse.ok("Your password is set. You can sign in now.", null);
    }

    @PostMapping("/forgot-password")
    public ApiResponse<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        limiter.resetRequested(body.email(), request.getRemoteAddr());
        auth.forgotPassword(body.email());
        return ApiResponse.ok("If that email has an account, we’ve sent it a link.", null);
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody SetPasswordRequest body) {
        auth.resetPassword(body.token(), body.password());
        return ApiResponse.ok("Your password is changed. You can sign in now.", null);
    }
}
