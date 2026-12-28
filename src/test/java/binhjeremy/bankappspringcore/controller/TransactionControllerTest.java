package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.config.ApplicaionConfig;
import binhjeremy.bankappspringcore.config.GlobalExceptionHandler;
import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.config.SecurityConfig;
import binhjeremy.bankappspringcore.exception.IdempotencyKeyReuseException;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransferResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TransactionController.class, properties = "bank.deposit.enabled=true")
@Import({GlobalExceptionHandler.class, SecurityConfig.class, ApplicaionConfig.class})
class TransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtUtil jwtUtil;

    @Test
    void transferReturnsSuccessfulApiResponse() throws Exception {
        when(accountService.transfer(eq("sender"), eq("receiver"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), isNull()))
                .thenReturn(new TransferResponse("TXN-1", "receiver", new BigDecimal("20"),
                        new BigDecimal("80"), LocalDateTime.parse("2026-01-01T10:00:00")));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Chuyển khoản thành công"))
                .andExpect(jsonPath("$.data.toUsername").value("receiver"))
                .andExpect(jsonPath("$.data.transferredAmount").value(20))
                .andExpect(jsonPath("$.data.remainingBalance").value(80));

        verify(accountService).transfer(eq("sender"), eq("receiver"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), isNull());
    }

    @Test
    void transferRejectsNonPositiveAmountWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":-20}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void transferMapsInsufficientFundsToConflict() throws Exception {
        when(accountService.transfer(eq("sender"), eq("receiver"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), isNull()))
                .thenThrow(new IllegalStateException("Insufficient funds"));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Insufficient funds"));
    }

    @Test
    void transferMapsMissingRecipientToNotFound() throws Exception {
        when(accountService.transfer(eq("sender"), eq("missing"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), isNull()))
                .thenThrow(new UsernameNotFoundException("missing"));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"missing","amount":20}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Không tìm thấy tài nguyên"));
    }

    @Test
    void transferMapsSelfTransferToConflict() throws Exception {
        when(accountService.transfer(eq("sender"), eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), isNull()))
                .thenThrow(new IllegalStateException("Cannot transfer to the same account"));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"sender","amount":20}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Cannot transfer to the same account"));
    }

    @Test
    void transferReturnsUnauthorized_whenNoTokenIsSent() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Chưa đăng nhập hoặc token không hợp lệ"));

        verifyNoInteractions(accountService);
    }

    @Test
    void transferReturnsUnauthorized_whenTokenIsInvalid() throws Exception {
        when(jwtUtil.extractUsername("bad-token"))
                .thenThrow(new IllegalArgumentException("Invalid JWT"));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .header("Authorization", "Bearer bad-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Chưa đăng nhập hoặc token không hợp lệ"));

        verifyNoInteractions(accountService);
    }

    @Test
    void transferPassesIdempotencyKeyToService() throws Exception {
        when(accountService.transfer(eq("sender"), eq("receiver"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), eq("key-123")))
                .thenReturn(new TransferResponse("ref-1", "receiver", new BigDecimal("20"),
                        new BigDecimal("80"), LocalDateTime.parse("2026-01-01T10:00:00")));

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .header("Idempotency-Key", "key-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.transactionId").value("ref-1"));
    }

    @Test
    void transferRejectsIdempotencyKeyLongerThan100Characters() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .header("Idempotency-Key", "k".repeat(101))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(accountService);
    }

    @Test
    void transferMapsIdempotencyKeyReuseToUnprocessableContent() throws Exception {
        when(accountService.transfer(eq("sender"), eq("receiver"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0), eq("key-123")))
                .thenThrow(new IdempotencyKeyReuseException());

        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .header("Idempotency-Key", "key-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":20}
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message").value("Idempotency-Key đã được dùng cho một giao dịch khác"));
    }

    @Test
    void depositReturnsUpdatedAccount_whenSuccessful() throws Exception {
        when(accountService.deposit(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0)))
                .thenReturn(new AccountResponse(1L, "sender", new BigDecimal("120")));

        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":20}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Nạp tiền thành công"))
                .andExpect(jsonPath("$.data.username").value("sender"))
                .andExpect(jsonPath("$.data.balance").value(120));

        verify(accountService).deposit(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0));
    }

    @Test
    void depositRejectsNegativeAmountWithBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":-20}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data.amount").value("Số tiền phải lớn hơn 0"));

        verifyNoInteractions(accountService);
    }

    @Test
    void withdrawReturnsUpdatedAccount_whenSuccessful() throws Exception {
        when(accountService.withdraw(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0)))
                .thenReturn(new AccountResponse(1L, "sender", new BigDecimal("80")));

        mockMvc.perform(post("/api/v1/transactions/withdraw")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":20}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Rút tiền thành công"))
                .andExpect(jsonPath("$.data.balance").value(80));

        verify(accountService).withdraw(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("20")) == 0));
    }

    @Test
    void withdrawReturnsConflict_whenFundsAreInsufficient() throws Exception {
        when(accountService.withdraw(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("200")) == 0)))
                .thenThrow(new IllegalStateException("Insufficient funds"));

        mockMvc.perform(post("/api/v1/transactions/withdraw")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":200}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Insufficient funds"));

        verify(accountService).withdraw(eq("sender"),
                argThat(amount -> amount.compareTo(new BigDecimal("200")) == 0));
    }

    @Test
    void depositRejectsAmountWithMoreThanTwoDecimals() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":10.555}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.amount")
                        .value("Số tiền tối đa 17 chữ số phần nguyên và 2 chữ số thập phân"));

        verifyNoInteractions(accountService);
    }

    @Test
    void transferRejectsAmountWithMoreThanTwoDecimals() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toUsername":"receiver","amount":0.001}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(accountService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=101", "size=0", "page=-1"})
    void historyRejectsOutOfRangePaging(String query) throws Exception {
        mockMvc.perform(get("/api/v1/transactions/history?" + query).with(user("sender")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(accountService);
    }

    @Test
    void historyAcceptsMaximumPageSize() throws Exception {
        when(accountService.getTransactionHistory("sender", 0, 100)).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/transactions/history?size=100").with(user("sender")))
                .andExpect(status().isOk());

        verify(accountService).getTransactionHistory("sender", 0, 100);
    }

    @Test
    void historyReturnsPaginatedTransactions() throws Exception {
        when(accountService.getTransactionHistory("sender", 0, 10)).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/transactions/history").with(user("sender")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.content").isEmpty());

        verify(accountService).getTransactionHistory("sender", 0, 10);
    }
}
