package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.models.DTO.request.ChangePasswordRequest;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {
    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<AccountResponse>> getMyProfile(
            @AuthenticationPrincipal(expression = "username") String username) {
        return ResponseEntity.ok(ApiResponse.success(accountService.getAccountProfile(username)));
    }

    @PutMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal(expression = "username") String username,
            @Valid @RequestBody ChangePasswordRequest changePasswordRequest) {
        accountService.changePassword(username, changePasswordRequest.oldPassword(), changePasswordRequest.newPassword());
        return ResponseEntity.ok(ApiResponse.success(null, "Đổi mật khẩu thành công"));
    }
}
