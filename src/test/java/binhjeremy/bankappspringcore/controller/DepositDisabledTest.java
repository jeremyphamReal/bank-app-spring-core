package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.config.ApplicaionConfig;
import binhjeremy.bankappspringcore.config.GlobalExceptionHandler;
import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.config.SecurityConfig;
import binhjeremy.bankappspringcore.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Default configuration (bank.deposit.enabled not set): nobody can create money via /deposit. */
@WebMvcTest(TransactionController.class)
@Import({GlobalExceptionHandler.class, SecurityConfig.class, ApplicaionConfig.class})
class DepositDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtUtil jwtUtil;

    @Test
    void depositIsForbiddenForAuthenticatedUsersByDefault() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":1000000}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(accountService);
    }

    @Test
    void depositStillRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":1000000}
                                """))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(accountService);
    }

    @Test
    void otherMoneyEndpointsAreUnaffected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/withdraw")
                        .with(user("sender"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":10}
                                """))
                .andExpect(status().isOk());
    }
}
