package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.config.LoginLockoutProperties;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.repository.AccountRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/** Counts wrong passwords and temporarily locks the account once the limit is reached. */
@Service
public class LoginAttemptService {
    private final AccountRepo accountRepo;
    private final AuditService auditService;
    private final LoginLockoutProperties lockout;

    public LoginAttemptService(AccountRepo accountRepo, AuditService auditService, LoginLockoutProperties lockout) {
        this.accountRepo = accountRepo;
        this.auditService = auditService;
        this.lockout = lockout;
    }

    @Transactional
    public void recordFailure(String username) {
        // Row lock: parallel guesses are counted one after another instead of overwriting each other.
        Optional<Account> found = accountRepo.findByUsernameWithLock(username);
        if (found.isEmpty()) {
            auditService.record(AuditEventType.LOGIN_FAILED, username, AuditOutcome.FAILURE, "Unknown username");
            return;
        }
        Account account = found.get();
        int attempts = account.getFailedLoginAttempts() + 1;
        if (attempts >= lockout.maxFailedAttempts()) {
            LocalDateTime lockedUntil = LocalDateTime.now().plus(lockout.lockDuration());
            account.setFailedLoginAttempts(0);
            account.setLockedUntil(lockedUntil);
            auditService.record(AuditEventType.ACCOUNT_LOCKED, account.getUsername(), AuditOutcome.FAILURE,
                    "Locked after " + attempts + " wrong passwords until " + lockedUntil);
        } else {
            account.setFailedLoginAttempts(attempts);
            auditService.record(AuditEventType.LOGIN_FAILED, account.getUsername(), AuditOutcome.FAILURE,
                    "Wrong password, attempt " + attempts + " of " + lockout.maxFailedAttempts());
        }
    }

    @Transactional
    public void recordSuccess(String username) {
        accountRepo.findByUsernameWithLock(username).ifPresent(account -> {
            account.setFailedLoginAttempts(0);
            account.setLockedUntil(null);
        });
        auditService.record(AuditEventType.LOGIN_SUCCESS, username, AuditOutcome.SUCCESS, null);
    }
}
