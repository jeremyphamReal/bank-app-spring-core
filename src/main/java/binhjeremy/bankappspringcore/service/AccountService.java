package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.config.TransferLimitProperties;
import binhjeremy.bankappspringcore.exception.IdempotencyKeyReuseException;
import binhjeremy.bankappspringcore.exception.UsernameAlreadyExistsException;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.AuditEventType;
import binhjeremy.bankappspringcore.models.AuditOutcome;
import binhjeremy.bankappspringcore.models.IdempotencyRecord;
import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransactionResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransferResponse;
import binhjeremy.bankappspringcore.models.Transaction;
import binhjeremy.bankappspringcore.repository.AccountRepo;
import binhjeremy.bankappspringcore.repository.IdempotencyRecordRepo;
import binhjeremy.bankappspringcore.repository.TransactionRepo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class AccountService implements UserDetailsService {
    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    private AccountRepo accountRepo;

    @Autowired
    private TransactionRepo transactionRepo;

    @Autowired
    private IdempotencyRecordRepo idempotencyRecordRepo;

    @Autowired
    private AuditService auditService;

    @Autowired
    private TransferLimitProperties transferLimits;

    @Transactional(readOnly = true)
    public Account findAccountByName(String username){
        return accountRepo.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Username not found"));
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountProfile(String username) {
        return AccountResponse.from(findAccountByName(username));
    }

    @Transactional
    public Account findAccountWithLock(String username) {
        return accountRepo.findByUsernameWithLock(username)
                .orElseThrow(() -> new UsernameNotFoundException("Username not found"));
    }
    @Transactional
    public Account registerAccount(String rawUsername, String password) {
        // Stored lowercase so "Alice" and "alice" can never become two different accounts.
        String username = rawUsername.trim().toLowerCase(Locale.ROOT);
        if (accountRepo.findByUsername(username).isPresent()) {
            throw new UsernameAlreadyExistsException();
        }
        Account account = new Account();
        account.setUsername(username);
        account.setPassword(passwordEncoder.encode(password));
        account.setBalance(BigDecimal.ZERO);
        Account saved;
        try {
            // The unique database constraint also catches concurrent registrations after the existence check.
            saved = accountRepo.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            throw new UsernameAlreadyExistsException();
        }
        auditService.record(AuditEventType.REGISTER, username, AuditOutcome.SUCCESS, null);
        return saved;
    }

    @Transactional
    public void changePassword(String username, String oldPassword, String newPassword) {
        Account account = accountRepo.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Username not found"));
        if(!passwordEncoder.matches(oldPassword, account.getPassword())){
            // Someone holding a stolen token may be guessing the password: keep the attempt on record.
            auditService.recordIndependently(AuditEventType.PASSWORD_CHANGED, username, AuditOutcome.FAILURE,
                    "Old password does not match");
            throw new IllegalArgumentException("Old password does not match");
        }
        if(passwordEncoder.matches(newPassword, account.getPassword())){
            throw new IllegalArgumentException("New password does not match old password");
        }
        account.setPassword(passwordEncoder.encode(newPassword));
        // Invalidates every token issued so far, including the one used for this request.
        account.setTokenVersion(account.getTokenVersion() + 1);
        accountRepo.save(account);
        auditService.record(AuditEventType.PASSWORD_CHANGED, username, AuditOutcome.SUCCESS,
                "All existing sessions revoked");
    }

    /** "Log out everywhere": every token issued before this call stops working. */
    @Transactional
    public void revokeAllSessions(String username) {
        Account account = findAccountWithLock(username);
        account.setTokenVersion(account.getTokenVersion() + 1);
        accountRepo.save(account);
        auditService.record(AuditEventType.SESSIONS_REVOKED, username, AuditOutcome.SUCCESS, null);
    }

    @Transactional
    public AccountResponse deposit(String username, BigDecimal amount) {
        validatePositiveAmount(amount);
        Account account = findAccountWithLock(username);
        account.setBalance(account.getBalance().add(amount));

        Transaction transaction = new Transaction(
                amount, TransactionType.DEPOSIT, LocalDateTime.now(), account
        );
        transaction.setBalanceAfter(account.getBalance());
        transactionRepo.save(transaction);
        auditService.record(AuditEventType.DEPOSIT, username, AuditOutcome.SUCCESS,
                "amount=" + amount.toPlainString() + " ref=" + transaction.getReferenceId());

        return AccountResponse.from(accountRepo.save(account));
    }

    @Transactional
    public AccountResponse withdraw(String username, BigDecimal amount) {
        validatePositiveAmount(amount);
        Account account = findAccountWithLock(username);
        if(account.getBalance().compareTo(amount) < 0){
            auditService.recordIndependently(AuditEventType.WITHDRAW, username, AuditOutcome.FAILURE,
                    "Insufficient funds, amount=" + amount.toPlainString());
            throw new IllegalStateException("Insufficient funds");
        }
        account.setBalance(account.getBalance().subtract(amount));

        Transaction transaction = new Transaction(
                amount, TransactionType.WITHDRAW, LocalDateTime.now(), account
        );
        transaction.setBalanceAfter(account.getBalance());
        transactionRepo.save(transaction);
        auditService.record(AuditEventType.WITHDRAW, username, AuditOutcome.SUCCESS,
                "amount=" + amount.toPlainString() + " ref=" + transaction.getReferenceId());

        return AccountResponse.from(accountRepo.save(account));
    }

    public Page<TransactionResponse> getTransactionHistory(String username, int page, int size){
        Pageable pageable = PageRequest.of(page, size);
        Page<Transaction> transactionPage = transactionRepo.findByAccountUsernameOrderByDateTimeDesc(username, pageable);
        return transactionPage.map(TransactionResponse::from);
    }

    @Override
    @Transactional
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Account account = findAccountByName(username);
        // A detached copy for the security context (no lazy collections that would fail outside a transaction).
        Account principal = new Account();
        principal.setId(account.getId());
        principal.setUsername(account.getUsername());
        principal.setPassword(account.getPassword());
        principal.setBalance(account.getBalance());
        principal.setLockedUntil(account.getLockedUntil());
        principal.setTokenVersion(account.getTokenVersion());
        principal.setAuthorities(authorities());
        return principal;
    }
    public Collection<? extends GrantedAuthority> authorities() {
        return Arrays.asList(new SimpleGrantedAuthority("User"));
    }

    @Transactional
    public TransferResponse transfer(String fromUsername, String toUsername, BigDecimal amount) {
        return transfer(fromUsername, toUsername, amount, null);
    }

    /**
     * @param idempotencyKey optional client-chosen key; repeating a request with the same key returns the
     *                       original result instead of transferring again (double click, network retry).
     */
    @Transactional
    public TransferResponse transfer(String fromUsername, String toUsername, BigDecimal amount,
                                     String idempotencyKey) {
        validatePositiveAmount(amount);
        if (Objects.equals(fromUsername, toUsername)) {
            throw new IllegalStateException("Cannot transfer to the same account");
        }
        if (amount.compareTo(transferLimits.perTransaction()) > 0) {
            throw rejectTransfer(fromUsername, toUsername, amount, "Transfer exceeds the per-transaction limit");
        }

        // Resolve both ids first (a plain read, no lock): the database decides which row each typed name means,
        // so "bob", "BOB" or a legacy accented name all map to one id, whatever its collation.
        Long fromId = accountRepo.findIdByUsername(fromUsername)
                .orElseThrow(() -> new UsernameNotFoundException("Deposit account does not exist"));
        Long toId = accountRepo.findIdByUsername(toUsername)
                .orElseThrow(() -> new UsernameNotFoundException("Receiving account does not exist"));
        if (fromId.equals(toId)) {
            throw new IllegalStateException("Cannot transfer to the same account");
        }

        // Always lock rows in ascending id order so that concurrent A->B and B->A transfers cannot each
        // hold one lock while waiting for the other (deadlock).
        Account fromAccount;
        Account toAccount;
        if (fromId < toId) {
            fromAccount = lockSender(fromId);
            toAccount = lockReceiver(toId);
        } else {
            toAccount = lockReceiver(toId);
            fromAccount = lockSender(fromId);
        }

        // Checked only after the row locks: a concurrent request with the same key waits for the first one
        // to commit and then finds its record here, instead of transferring a second time.
        if (idempotencyKey != null) {
            Optional<IdempotencyRecord> previous =
                    idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(fromAccount.getId(), idempotencyKey);
            if (previous.isPresent()) {
                return replayTransfer(previous.get(), toAccount, amount);
            }
        }

        if(fromAccount.getBalance().compareTo(amount) < 0){
            throw rejectTransfer(fromUsername, toUsername, amount, "Insufficient funds");
        }
        // Also under the sender's lock, so parallel transfers cannot together exceed the daily limit.
        BigDecimal sentToday = Objects.requireNonNullElse(transactionRepo.sumAmountSince(
                fromAccount, TransactionType.TRANSFER_OUT, LocalDate.now().atStartOfDay()), BigDecimal.ZERO);
        if (sentToday.add(amount).compareTo(transferLimits.daily()) > 0) {
            throw rejectTransfer(fromUsername, toUsername, amount, "Transfer exceeds the daily limit");
        }
        fromAccount.setBalance(fromAccount.getBalance().subtract(amount));
        toAccount.setBalance(toAccount.getBalance().add(amount));

        accountRepo.save(fromAccount);
        accountRepo.save(toAccount);

        // Both legs share one reference so the transfer can be looked up from either side.
        String referenceId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();

        Transaction debitTransaction = new Transaction(
                amount, TransactionType.TRANSFER_OUT, now, fromAccount
        );
        debitTransaction.setReferenceId(referenceId);
        debitTransaction.setCounterpartyUsername(toAccount.getUsername());
        debitTransaction.setBalanceAfter(fromAccount.getBalance());
        transactionRepo.save(debitTransaction);

        Transaction creditTransaction = new Transaction(
                amount, TransactionType.TRANSFER_IN, now, toAccount
        );
        creditTransaction.setReferenceId(referenceId);
        creditTransaction.setCounterpartyUsername(fromAccount.getUsername());
        creditTransaction.setBalanceAfter(toAccount.getBalance());
        transactionRepo.save(creditTransaction);

        if (idempotencyKey != null) {
            saveIdempotencyRecord(fromAccount, idempotencyKey, toAccount.getUsername(), amount, referenceId, now);
        }
        auditService.record(AuditEventType.TRANSFER, fromUsername, AuditOutcome.SUCCESS,
                "amount=" + amount.toPlainString() + " to=" + toAccount.getUsername() + " ref=" + referenceId);

        return new TransferResponse(
                referenceId,
                toAccount.getUsername(),
                amount,
                fromAccount.getBalance(),
                now
        );
    }

    private TransferResponse replayTransfer(IdempotencyRecord previous, Account toAccount, BigDecimal amount) {
        if (!previous.getToUsername().equals(toAccount.getUsername())
                || previous.getAmount().compareTo(amount) != 0) {
            throw new IdempotencyKeyReuseException();
        }
        Transaction debit = transactionRepo
                .findByReferenceIdAndType(previous.getReferenceId(), TransactionType.TRANSFER_OUT)
                .orElseThrow(() -> new IllegalStateException("Original transfer not found"));
        auditService.record(AuditEventType.TRANSFER_REPLAYED, previous.getAccount().getUsername(),
                AuditOutcome.SUCCESS, "ref=" + previous.getReferenceId());
        return new TransferResponse(
                previous.getReferenceId(),
                debit.getCounterpartyUsername(),
                debit.getAmount(),
                debit.getBalanceAfter(),
                debit.getDateTime()
        );
    }

    private void saveIdempotencyRecord(Account fromAccount, String idempotencyKey, String toUsername,
                                       BigDecimal amount, String referenceId, LocalDateTime now) {
        IdempotencyRecord record = new IdempotencyRecord();
        record.setAccount(fromAccount);
        record.setIdempotencyKey(idempotencyKey);
        record.setToUsername(toUsername);
        record.setAmount(amount);
        record.setReferenceId(referenceId);
        record.setCreatedAt(now);
        try {
            idempotencyRecordRepo.saveAndFlush(record);
        } catch (DataIntegrityViolationException ex) {
            // Unique (account, key) violated: another request with this key won the race. Rolling this one
            // back guarantees the money moves only once.
            throw new IllegalStateException("A request with this Idempotency-Key is already being processed");
        }
    }

    /** Records the rejection in its own transaction (it must survive the rollback) and builds the error. */
    private IllegalStateException rejectTransfer(String fromUsername, String toUsername, BigDecimal amount,
                                                 String reason) {
        auditService.recordIndependently(AuditEventType.TRANSFER, fromUsername, AuditOutcome.FAILURE,
                reason + ", amount=" + amount.toPlainString() + " to=" + toUsername);
        return new IllegalStateException(reason);
    }

    private Account lockSender(Long id) {
        return accountRepo.findByIdWithLock(id)
                .orElseThrow(() -> new UsernameNotFoundException("Deposit account does not exist"));
    }

    private Account lockReceiver(Long id) {
        return accountRepo.findByIdWithLock(id)
                .orElseThrow(() -> new UsernameNotFoundException("Receiving account does not exist"));
    }

    private void validatePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        // The money columns store 2 decimals; anything finer would be silently rounded by the database.
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Amount must have at most 2 decimal places");
        }
    }
}
