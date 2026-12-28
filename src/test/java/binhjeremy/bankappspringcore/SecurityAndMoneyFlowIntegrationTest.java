package binhjeremy.bankappspringcore;

import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditLog;
import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.repository.AccountRepo;
import binhjeremy.bankappspringcore.repository.AuditLogRepo;
import binhjeremy.bankappspringcore.repository.TransactionRepo;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End to end through the real security filter chain, services, JPA queries and an H2 database.
 * Each test uses its own usernames because the in-memory database is shared with other test classes.
 */
@SpringBootTest(properties = {
        "bank.deposit.enabled=true",
        "bank.transfer-limits.per-transaction=500",
        "bank.transfer-limits.daily=800",
        "bank.login-lockout.max-failed-attempts=3"
})
@AutoConfigureMockMvc
class SecurityAndMoneyFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepo accountRepo;
    @Autowired
    private TransactionRepo transactionRepo;
    @Autowired
    private AuditLogRepo auditLogRepo;

    @Test
    void repeatedIdempotencyKeyMovesMoneyOnlyOnce() throws Exception {
        String sender = uniqueName("idem-s");
        String receiver = uniqueName("idem-r");
        String token = registerAndLogin(sender);
        registerAndLogin(receiver);
        deposit(token, "1000");

        String first = transfer(token, receiver, "100", "key-1")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String retry = transfer(token, receiver, "100", "key-1")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertEquals((String) JsonPath.read(first, "$.data.transactionId"),
                JsonPath.read(retry, "$.data.transactionId"));
        assertEquals(0, new BigDecimal("900").compareTo(balanceOf(sender)));
        assertEquals(0, new BigDecimal("100").compareTo(balanceOf(receiver)));

        transfer(token, receiver, "150", "key-1").andExpect(status().isUnprocessableContent());
        assertEquals(0, new BigDecimal("900").compareTo(balanceOf(sender)));
    }

    @Test
    void perTransactionAndDailyLimitsAreEnforced() throws Exception {
        String sender = uniqueName("lim-s");
        String receiver = uniqueName("lim-r");
        String token = registerAndLogin(sender);
        registerAndLogin(receiver);
        deposit(token, "5000");

        transfer(token, receiver, "600", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Transfer exceeds the per-transaction limit"));
        transfer(token, receiver, "500", null).andExpect(status().isOk());
        transfer(token, receiver, "300", null).andExpect(status().isOk());   // 800 today: exactly the limit
        transfer(token, receiver, "0.01", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Transfer exceeds the daily limit"));

        assertEquals(0, new BigDecimal("4200").compareTo(balanceOf(sender)));
        // Rejections are audited even though their transactions rolled back.
        List<AuditLog> rejected = auditLogRepo.findByUsernameOrderByIdAsc(sender).stream()
                .filter(entry -> entry.getEventType() == AuditEventType.TRANSFER
                        && entry.getOutcome().name().equals("FAILURE"))
                .toList();
        assertEquals(2, rejected.size());
    }

    @Test
    void repeatedWrongPasswordsLockTheAccountEvenForTheCorrectPassword() throws Exception {
        String username = uniqueName("lock");
        register(username);

        for (int i = 0; i < 3; i++) {
            login(username, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(username, "password123").andExpect(status().isLocked());
    }

    @Test
    void logoutAllAndPasswordChangeRevokeExistingTokens() throws Exception {
        String username = uniqueName("revoke");
        String firstToken = registerAndLogin(username);

        mockMvc.perform(get("/api/v1/accounts/me").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/logout-all").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/accounts/me").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isUnauthorized());

        String secondToken = loginToken(username, "password123");
        mockMvc.perform(put("/api/v1/accounts/change-password")
                        .header("Authorization", "Bearer " + secondToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"password123\",\"newPassword\":\"new-password-456\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/accounts/me").header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isUnauthorized());

        String thirdToken = loginToken(username, "new-password-456");
        mockMvc.perform(get("/api/v1/accounts/me").header("Authorization", "Bearer " + thirdToken))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ helpers

    private static String uniqueName(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private void register(String username) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated());
    }

    private String registerAndLogin(String username) throws Exception {
        register(username);
        return loginToken(username, "password123");
    }

    private org.springframework.test.web.servlet.ResultActions login(String username, String password)
            throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private String loginToken(String username, String password) throws Exception {
        String body = login(username, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.token");
    }

    private void deposit(String token, String amount) throws Exception {
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + "}"))
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions transfer(
            String token, String to, String amount, String idempotencyKey) throws Exception {
        var request = post("/api/v1/transactions/transfer")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"toUsername\":\"" + to + "\",\"amount\":" + amount + "}");
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    private BigDecimal balanceOf(String username) {
        return accountRepo.findByUsername(username).orElseThrow().getBalance();
    }
}
