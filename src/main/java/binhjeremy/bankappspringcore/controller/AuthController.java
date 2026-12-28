package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.models.DTO.Login.LoginRequest;
import binhjeremy.bankappspringcore.models.DTO.Login.LoginResponse;
import binhjeremy.bankappspringcore.models.DTO.RegisterRequest;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import binhjeremy.bankappspringcore.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService authService;
    private final AccountService accountService;

    public AuthController(AuthService authService, AccountService accountService) {
        this.authService = authService;
        this.accountService = accountService;
    }

    /** Revokes every token of the current user, on every device (including the one sending this request). */
    @PostMapping("/logout-all")
    public ResponseEntity<ApiResponse<Void>> logoutAll(
            @AuthenticationPrincipal(expression = "username") String username) {
        accountService.revokeAllSessions(username);
        return ResponseEntity.ok(ApiResponse.success(null, "Đã đăng xuất khỏi tất cả thiết bị"));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AccountResponse>> register(@Valid @RequestBody RegisterRequest request) {
        AccountResponse account = AccountResponse.from(
                accountService.registerAccount(request.username(), request.password()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(account, "Đăng ký thành công"));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request.username(), request.password());
        return ResponseEntity.ok(ApiResponse.success(response, "Đăng nhập thành công"));
    }
}
