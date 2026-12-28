package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.config.ApplicaionConfig;
import binhjeremy.bankappspringcore.config.GlobalExceptionHandler;
import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.config.SecurityConfig;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@Import({GlobalExceptionHandler.class, SecurityConfig.class, ApplicaionConfig.class})
class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtUtil jwtUtil;

    @Test
    void getMyProfileReturnsAuthenticatedUsersAccount() throws Exception {
        when(accountService.getAccountProfile("testuser"))
                .thenReturn(new AccountResponse(1L, "testuser", new BigDecimal("1000")));

        mockMvc.perform(get("/api/v1/accounts/me").with(user("testuser")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.username").value("testuser"))
                .andExpect(jsonPath("$.data.balance").value(1000));

        verify(accountService).getAccountProfile("testuser");
    }

    @Test
    void changePasswordSucceeds_whenRequestIsValid() throws Exception {
        mockMvc.perform(put("/api/v1/accounts/change-password")
                        .with(user("testuser"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"oldPassword":"old-password","newPassword":"new-password-123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Đổi mật khẩu thành công"));

        verify(accountService).changePassword("testuser", "old-password", "new-password-123");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"oldPassword\":\"old-password\",\"newPassword\":\"short\"}",
            "{\"oldPassword\":\"\",\"newPassword\":\"new-password-123\"}",
            "{\"oldPassword\":\"old-password\"}",
            "{}"
    })
    void changePasswordRejectsInvalidRequest(String body) throws Exception {
        mockMvc.perform(put("/api/v1/accounts/change-password")
                        .with(user("testuser"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(accountService);
    }

    @Test
    void changePasswordRejectsPasswordLongerThanBcryptLimit() throws Exception {
        String tooLong = "a".repeat(73);

        mockMvc.perform(put("/api/v1/accounts/change-password")
                        .with(user("testuser"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"old-password\",\"newPassword\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.newPassword").value("Mật khẩu mới phải từ 8 đến 72 ký tự"));

        verifyNoInteractions(accountService);
    }
}
