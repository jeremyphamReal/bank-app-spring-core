package binhjeremy.bankappspringcore.controller;

import binhjeremy.bankappspringcore.config.ApplicaionConfig;
import binhjeremy.bankappspringcore.config.GlobalExceptionHandler;
import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.config.SecurityConfig;
import binhjeremy.bankappspringcore.exception.UsernameAlreadyExistsException;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.DTO.Login.LoginResponse;
import binhjeremy.bankappspringcore.service.AccountService;
import binhjeremy.bankappspringcore.service.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@Import({GlobalExceptionHandler.class, SecurityConfig.class, ApplicaionConfig.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AccountService accountService;

    @MockitoBean
    private JwtUtil jwtUtil;

    @Test
    void loginSucceeds_whenCredentialsAreValid() throws Exception {
        String username = "testuser";
        String password = "password123";
        String token = "generated-jwt-token";

        when(authService.login(username, password)).thenReturn(new LoginResponse(token));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "testuser",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Đăng nhập thành công"))
                .andExpect(jsonPath("$.data.token").value(token));

        verify(authService).login(username, password);
    }

    @Test
    void loginReturnsUnauthorized_whenPasswordIsIncorrect() throws Exception {
        String username = "testuser";
        String password = "wrong";
        when(authService.login("testuser", "wrong"))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "testuser",
                                  "password": "wrong"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Tài khoản hoặc mật khẩu không chính xác"));

        verify(authService).login(username, password);
    }

    @Test
    void loginReturnsBadRequest_whenPasswordIsBlank() throws Exception {
        // Gửi request với password rỗng
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "testuser",
                                  "password": ""
                                }
                                """))
                .andExpect(status().isBadRequest()) // Kỳ vọng 400
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Dữ liệu không hợp lệ"))
                .andExpect(jsonPath("$.data.password").exists()); // Kiểm tra lỗi chi tiết của trường password

        // Verify: Không được gọi vào service
        verify(authService, org.mockito.Mockito.never()).login(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void registerReturnsCreatedAccount_whenRequestIsValid() throws Exception {
        Account saved = new Account();
        saved.setId(7L);
        saved.setUsername("alice");
        saved.setBalance(BigDecimal.ZERO);
        when(accountService.registerAccount("Alice", "password123")).thenReturn(saved);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"Alice","password":"password123"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.message").value("Đăng ký thành công"))
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.username").value("alice"))
                .andExpect(jsonPath("$.data.balance").value(0))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    void registerReturnsConflict_whenUsernameIsTaken() throws Exception {
        when(accountService.registerAccount("alice", "password123"))
                .thenThrow(new UsernameAlreadyExistsException());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"password123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Tên đăng nhập đã tồn tại"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"username\":\"ab\",\"password\":\"password123\"}",
            "{\"username\":\"has space\",\"password\":\"password123\"}",
            "{\"username\":\"vietnamese-ă\",\"password\":\"password123\"}",
            "{\"username\":\"alice\",\"password\":\"short\"}",
            "{\"username\":\"alice\"}",
            "{}"
    })
    void registerRejectsInvalidRequest(String body) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(accountService);
    }

    @Test
    void loginReturnsLocked_whenAccountIsTemporarilyLocked() throws Exception {
        when(authService.login("testuser", "password123")).thenThrow(new LockedException("locked"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"testuser","password":"password123"}
                                """))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.status").value(423))
                .andExpect(jsonPath("$.message")
                        .value("Tài khoản tạm khóa do đăng nhập sai nhiều lần. Vui lòng thử lại sau"));
    }

    @Test
    void logoutAllRevokesSessionsOfTheCurrentUser() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout-all").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Đã đăng xuất khỏi tất cả thiết bị"));

        verify(accountService).revokeAllSessions("alice");
    }

    @Test
    void logoutAllRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout-all"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(accountService);
    }
}
