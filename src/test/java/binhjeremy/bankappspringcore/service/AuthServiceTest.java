package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.models.DTO.Login.LoginResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private LoginAttemptService loginAttemptService;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private AuthService authService;

    @Test
    void loginIssuesTokenForStoredUsernameAndCurrentTokenVersion() {
        Account principal = new Account();
        principal.setUsername("alice");
        principal.setTokenVersion(3);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        when(jwtUtil.generateToken("alice", 3)).thenReturn("jwt-token");

        // Typed with different case; the token must carry the stored name or the JWT filter rejects it.
        LoginResponse response = authService.login("Alice", "password");

        assertEquals("jwt-token", response.token());
        verify(loginAttemptService).recordSuccess("alice");
        verify(loginAttemptService, never()).recordFailure(any());
    }

    @Test
    void wrongPasswordIsCountedAndNoTokenIsIssued() {
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThrows(BadCredentialsException.class, () -> authService.login("testuser", "wrong"));

        verify(loginAttemptService).recordFailure("testuser");
        verifyNoInteractions(jwtUtil);
    }

    @Test
    void lockedAccountIsAuditedButNotCountedAsAnotherAttempt() {
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new LockedException("locked"));

        assertThrows(LockedException.class, () -> authService.login("testuser", "password"));

        verify(auditService).record(AuditEventType.LOGIN_BLOCKED, "testuser", AuditOutcome.FAILURE,
                "Account temporarily locked");
        verifyNoInteractions(loginAttemptService, jwtUtil);
    }
}
