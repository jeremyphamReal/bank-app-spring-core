package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.models.DTO.request.AmountRequest;
import binhjeremy.bankappspringcore.models.DTO.request.TransferRequest;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransactionResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransferResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {
    private final AccountService accountService;
    public TransactionController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping("/transfer")
    public ResponseEntity<ApiResponse<TransferResponse>> transfer(
            @RequestBody @Valid TransferRequest transferRequest,
            @AuthenticationPrincipal(expression = "username") String username) {
        TransferResponse response = accountService.transfer(
                username,
                transferRequest.toUsername(),
                transferRequest.amount()
        );
        return ResponseEntity.ok(ApiResponse.success(response, "Chuyển khoản thành công"));
    }

    @PostMapping("/deposit")
    public ResponseEntity<ApiResponse<AccountResponse>> deposit(
            @RequestBody @Valid AmountRequest amountRequest,
            @AuthenticationPrincipal(expression = "username") String username) {
        AccountResponse response = accountService.deposit(username, amountRequest.amount());
        return ResponseEntity.ok(ApiResponse.success(response, "Nạp tiền thành công"));
    }

    @PostMapping("/withdraw")
    public ResponseEntity<ApiResponse<AccountResponse>> withdraw(
            @RequestBody @Valid AmountRequest amountRequest,
            @AuthenticationPrincipal(expression = "username") String username) {
        AccountResponse response = accountService.withdraw(username, amountRequest.amount());
        return ResponseEntity.ok(ApiResponse.success(response, "Rút tiền thành công"));
    }

    @GetMapping("/history")
    public ResponseEntity<ApiResponse<Page<TransactionResponse>>> history(
            @AuthenticationPrincipal(expression = "username") String username,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Page<TransactionResponse> history =  accountService.getTransactionHistory(username, page, size);

        return ResponseEntity.ok(ApiResponse.success(history));
    }
}
