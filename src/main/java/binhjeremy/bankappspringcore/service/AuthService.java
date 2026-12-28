package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.config.JwtUtil;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.models.DTO.Login.LoginResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;

    public AuthService(AuthenticationManager authenticationManager, JwtUtil jwtUtil,
                       LoginAttemptService loginAttemptService, AuditService auditService) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.loginAttemptService = loginAttemptService;
        this.auditService = auditService;
    }

    public LoginResponse login(String username, String password) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password));
        } catch (BadCredentialsException ex) {
            loginAttemptService.recordFailure(username);
            throw ex;
        } catch (LockedException ex) {
            // Refused before the password was even checked, so it does not count as another attempt.
            auditService.record(AuditEventType.LOGIN_BLOCKED, username, AuditOutcome.FAILURE,
                    "Account temporarily locked");
            throw ex;
        }
        // Use the stored username, not the typed one: with a case-insensitive collation "Alice" logs in as
        // "alice", and the token subject must match the account for the JWT filter to accept it.
        Account account = (Account) authentication.getPrincipal();
        loginAttemptService.recordSuccess(account.getUsername());
        return new LoginResponse(jwtUtil.generateToken(account.getUsername(), account.getTokenVersion()));
    }
}
