package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.config.LoginLockoutProperties;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.repository.AccountRepo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {
    @Mock
    private AccountRepo accountRepo;
    @Mock
    private AuditService auditService;

    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        service = new LoginAttemptService(accountRepo, auditService,
                new LoginLockoutProperties(3, Duration.ofMinutes(15)));
    }

    @Test
    void failureForUnknownUsernameIsOnlyAudited() {
        when(accountRepo.findByUsernameWithLock("ghost")).thenReturn(Optional.empty());

        service.recordFailure("ghost");

        verify(auditService).record(AuditEventType.LOGIN_FAILED, "ghost", AuditOutcome.FAILURE, "Unknown username");
    }

    @Test
    void failureBelowTheLimitIncrementsTheCounter() {
        Account account = account(1);
        when(accountRepo.findByUsernameWithLock("bob")).thenReturn(Optional.of(account));

        service.recordFailure("bob");

        assertEquals(2, account.getFailedLoginAttempts());
        assertNull(account.getLockedUntil());
        assertTrue(account.isAccountNonLocked());
        verify(auditService).record(AuditEventType.LOGIN_FAILED, "bob", AuditOutcome.FAILURE,
                "Wrong password, attempt 2 of 3");
    }

    @Test
    void failureReachingTheLimitLocksTheAccountAndResetsTheCounter() {
        Account account = account(2);
        when(accountRepo.findByUsernameWithLock("bob")).thenReturn(Optional.of(account));
        LocalDateTime before = LocalDateTime.now();

        service.recordFailure("bob");

        assertEquals(0, account.getFailedLoginAttempts());
        assertFalse(account.isAccountNonLocked());
        assertFalse(account.getLockedUntil().isBefore(before.plusMinutes(15)));
        verify(auditService).record(eq(AuditEventType.ACCOUNT_LOCKED), eq("bob"), eq(AuditOutcome.FAILURE),
                startsWith("Locked after 3 wrong passwords until "));
    }

    @Test
    void successClearsCounterAndExpiredLock() {
        Account account = account(2);
        account.setLockedUntil(LocalDateTime.now().minusMinutes(1));
        when(accountRepo.findByUsernameWithLock("bob")).thenReturn(Optional.of(account));

        service.recordSuccess("bob");

        assertEquals(0, account.getFailedLoginAttempts());
        assertNull(account.getLockedUntil());
        verify(auditService).record(AuditEventType.LOGIN_SUCCESS, "bob", AuditOutcome.SUCCESS, null);
    }

    @Test
    void successForMissingAccountIsStillAudited() {
        when(accountRepo.findByUsernameWithLock("bob")).thenReturn(Optional.empty());

        service.recordSuccess("bob");

        verify(auditService).record(AuditEventType.LOGIN_SUCCESS, "bob", AuditOutcome.SUCCESS, null);
    }

    @Test
    void lockExpiresByItself() {
        Account account = account(0);
        account.setLockedUntil(LocalDateTime.now().minusSeconds(1));
        assertTrue(account.isAccountNonLocked());
        account.setLockedUntil(LocalDateTime.now().plusMinutes(1));
        assertFalse(account.isAccountNonLocked());
    }

    private Account account(int failedAttempts) {
        Account account = new Account();
        account.setUsername("bob");
        account.setFailedLoginAttempts(failedAttempts);
        return account;
    }
}
