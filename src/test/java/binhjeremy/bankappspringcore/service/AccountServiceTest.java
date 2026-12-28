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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AccountServiceTest {
    @Mock
    private AccountRepo accountRepo;
    @Mock
    private TransactionRepo transactionRepo;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private IdempotencyRecordRepo idempotencyRecordRepo;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private AccountService accountService;

    @BeforeEach
    void setTransferLimits() {
        ReflectionTestUtils.setField(accountService, "transferLimits",
                new TransferLimitProperties(new BigDecimal("1000000"), new BigDecimal("2000000")));
    }

    @Test
    void register_shouldThrowException_whenUsernameAlreadyExists() {
        when(accountRepo.findByUsername("existing")).thenReturn(Optional.of(new Account()));

        assertThrows(UsernameAlreadyExistsException.class,
                () -> accountService.registerAccount("existing", "password"));

        verify(accountRepo, never()).saveAndFlush(any(Account.class));
    }

    @Test
    void register_shouldThrowException_whenConcurrentRegistrationHappens() {
        when(accountRepo.findByUsername("new-user")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password")).thenReturn("encoded-password");
        when(accountRepo.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate username"));

        assertThrows(UsernameAlreadyExistsException.class,
                () -> accountService.registerAccount("new-user", "password"));
    }

    @Test
    void register_shouldSaveAccount_whenUsernameIsUnique() {
        when(accountRepo.findByUsername("new-user")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password")).thenReturn("encoded-password");
        when(accountRepo.saveAndFlush(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account account = accountService.registerAccount("new-user", "password");

        assertEquals("new-user", account.getUsername());
        assertEquals("encoded-password", account.getPassword());
        assertEquals(BigDecimal.ZERO, account.getBalance());
        verify(accountRepo).saveAndFlush(account);
    }

    @Test
    void register_normalizesUsernameToTrimmedLowercase() {
        when(accountRepo.findByUsername("alice")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("password")).thenReturn("encoded-password");
        when(accountRepo.saveAndFlush(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Account account = accountService.registerAccount("  Alice ", "password");

        assertEquals("alice", account.getUsername());
        verify(accountRepo).findByUsername("alice");
    }

    @Test
    void findAccountByName_returnsExistingAccount() {
        Account account = account("existing", "10");
        when(accountRepo.findByUsername("existing")).thenReturn(Optional.of(account));

        assertSame(account, accountService.findAccountByName("existing"));
    }

    @Test
    void findAccountByName_throwsWhenUserDoesNotExist() {
        when(accountRepo.findByUsername("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.findAccountByName("missing"));
    }

    @Test
    void getAccountProfile_mapsAccountToResponse() {
        Account account = account("profile-user", "25");
        when(accountRepo.findByUsername("profile-user")).thenReturn(Optional.of(account));

        AccountResponse response = accountService.getAccountProfile("profile-user");

        assertEquals("profile-user", response.username());
        assertEquals(new BigDecimal("25"), response.balance());
    }

    @Test
    void findAccountWithLock_returnsAccountAndThrowsForMissingAccount() {
        Account account = account("locked-user", "25");
        when(accountRepo.findByUsernameWithLock("locked-user")).thenReturn(Optional.of(account));
        when(accountRepo.findByUsernameWithLock("missing")).thenReturn(Optional.empty());

        assertSame(account, accountService.findAccountWithLock("locked-user"));
        assertThrows(UsernameNotFoundException.class, () -> accountService.findAccountWithLock("missing"));
    }

    @Test
    void changePassword_updatesPasswordWhenOldPasswordMatchesAndNewPasswordDiffers() {
        Account account = account("user", "0");
        account.setPassword("old-encoded");
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old", "old-encoded")).thenReturn(true);
        when(passwordEncoder.matches("new", "old-encoded")).thenReturn(false);
        when(passwordEncoder.encode("new")).thenReturn("new-encoded");

        accountService.changePassword("user", "old", "new");

        assertEquals("new-encoded", account.getPassword());
        verify(accountRepo).save(account);
    }

    @Test
    void changePassword_throwsWhenUserDoesNotExist() {
        when(accountRepo.findByUsername("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> accountService.changePassword("missing", "old", "new"));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void changePassword_throwsWhenOldPasswordDoesNotMatch() {
        Account account = account("user", "0");
        account.setPassword("old-encoded");
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "old-encoded")).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
                () -> accountService.changePassword("user", "wrong", "new"));
        verify(accountRepo, never()).save(any(Account.class));
    }

    @Test
    void changePassword_throwsWhenNewPasswordIsSameAsOld() {
        Account account = account("user", "0");
        account.setPassword("old-encoded");
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old", "old-encoded")).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> accountService.changePassword("user", "old", "old"));
        verify(accountRepo, never()).save(any(Account.class));
    }

    @Test
    void deposit_shouldIncreaseBalanceAndSaveTransaction_whenHappyPath() {
        String username = "binhjeremy";
        BigDecimal initialBalance = new BigDecimal("10000000");
        BigDecimal depositAmount = new BigDecimal("200000");
        BigDecimal expectedBalance = new BigDecimal("10200000");

        Account account = new Account();
        account.setUsername(username);
        account.setBalance(initialBalance);

        when(accountRepo.findByUsernameWithLock(username)).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);
        when(transactionRepo.save(ArgumentMatchers.any(Transaction.class))).thenAnswer(i -> i.getArgument(0));

        AccountResponse updatedAccount = accountService.deposit(username, depositAmount);
        assertEquals(expectedBalance, updatedAccount.balance());
        assertEquals(expectedBalance, account.getBalance());

        verify(accountRepo, times(1)).findByUsernameWithLock(username);
        verify(accountRepo, times(1)).save(account);
        verify(transactionRepo).save(argThat(transaction ->
                transaction.getAmount().equals(depositAmount)
                        && transaction.getType() == TransactionType.DEPOSIT
                        && transaction.getAccount() == account));
        verify(accountRepo, times(1)).save(any(Account.class));
        verify(transactionRepo, times(1)).save(any(Transaction.class));
    }

    @Test
    void deposit_rejectsNonPositiveAmountsBeforeLoadingAccount() {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.deposit("user", new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class,
                () -> accountService.deposit("user", BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> accountService.deposit("user", null));
        verifyNoInteractions(accountRepo, transactionRepo);
    }

    @Test
    void deposit_throwsWhenAccountDoesNotExist() {
        when(accountRepo.findByUsernameWithLock("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> accountService.deposit("missing", BigDecimal.ONE));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void withdraw_shouldDecreaseBalanceAndSaveTransaction_whenHappyPath() {
        String username = "binhjeremy";
        BigDecimal initialBalance = new BigDecimal("10000000");
        BigDecimal withdrawAmount = new BigDecimal("200000");
        BigDecimal expectedBalance = new BigDecimal("9800000");

        Account account = new Account();
        account.setUsername(username);
        account.setBalance(initialBalance);

        when(accountRepo.findByUsernameWithLock(username)).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);

        AccountResponse updatedAccount = accountService.withdraw(username, withdrawAmount);

        assertEquals(expectedBalance, updatedAccount.balance());
        verify(accountRepo).findByUsernameWithLock(username);
        verify(accountRepo).save(account);
        verify(transactionRepo).save(argThat(transaction ->
                transaction.getAmount().equals(withdrawAmount)
                        && transaction.getType() == TransactionType.WITHDRAW
                        && transaction.getAccount() == account));
    }

    @Test
    void withdraw_shouldSucceed_whenWithdrawingExactBalance() {
        BigDecimal exactBalance = new BigDecimal("100000");
        Account account = account("user", "100000");
        when(accountRepo.findByUsernameWithLock("user")).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);

        AccountResponse response = accountService.withdraw("user", exactBalance);

        assertEquals(BigDecimal.ZERO, response.balance());
        assertEquals(BigDecimal.ZERO, account.getBalance());
        verify(transactionRepo).save(argThat(transaction ->
                transaction.getAmount().equals(exactBalance)
                        && transaction.getType() == TransactionType.WITHDRAW
                        && transaction.getAccount() == account));
    }

    @Test
    void withdraw_rejectsNonPositiveAmountsBeforeLoadingAccount() {
        assertThrows(IllegalArgumentException.class,
                        () -> accountService.withdraw("user", new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class,
                        () -> accountService.withdraw("user", BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> accountService.withdraw("user", null));
        verifyNoInteractions(accountRepo, transactionRepo);
    }

    @Test
    void withdraw_throwsWhenAccountDoesNotExist() {
        when(accountRepo.findByUsernameWithLock("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                        () -> accountService.withdraw("missing", BigDecimal.ONE));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void withdraw_shouldThrowException_whenInsufficientFunds() {
        String username = "binhjeremy";
        BigDecimal balance = new BigDecimal("100000");
        BigDecimal withdrawAmount = new BigDecimal("200000");

        Account account = new Account();
        account.setUsername(username);
        account.setBalance(balance);
        when(accountRepo.findByUsernameWithLock(username)).thenReturn(Optional.of(account));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> accountService.withdraw(username, withdrawAmount)
        );

        assertEquals("Insufficient funds", exception.getMessage());
        assertEquals(balance, account.getBalance());
        verify(accountRepo).findByUsernameWithLock(username);
        verify(accountRepo, never()).save(any(Account.class));
        verify(transactionRepo, never()).save(any(Transaction.class));
    }

    @Test
    void getTransactionHistory_mapsPageAndUsesRequestedPagination() {
        Transaction transaction = new Transaction(BigDecimal.TEN, TransactionType.DEPOSIT,
                LocalDateTime.now(), account("user", "10"));
        Page<Transaction> transactions = new PageImpl<>(List.of(transaction));
        when(transactionRepo.findByAccountUsernameOrderByDateTimeDesc("user", PageRequest.of(1, 5)))
                .thenReturn(transactions);

        Page<TransactionResponse> result = accountService.getTransactionHistory("user", 1, 5);

        assertEquals(1, result.getTotalElements());
        assertEquals(TransactionType.DEPOSIT, result.getContent().get(0).type());
        verify(transactionRepo).findByAccountUsernameOrderByDateTimeDesc("user", PageRequest.of(1, 5));
    }

    @Test
    void loadUserByUsername_returnsUserDetailsAndAuthorities() {
        Account storedAccount = account("user", "20");
        storedAccount.setId(7L);
        storedAccount.setPassword("encoded-password");
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(storedAccount));

        Account loadedAccount = (Account) accountService.loadUserByUsername("user");

        assertEquals(7L, loadedAccount.getId());
        assertEquals("user", loadedAccount.getUsername());
        assertEquals("encoded-password", loadedAccount.getPassword());
        assertEquals(new BigDecimal("20"), loadedAccount.getBalance());
        assertEquals(List.of(new SimpleGrantedAuthority("User")), loadedAccount.getAuthorities());
    }

    @Test
    void loadUserByUsername_throwsWhenUserDoesNotExist() {
        when(accountRepo.findByUsername("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> accountService.loadUserByUsername("missing"));
    }

    @Test
    void authorities_returnsUserAuthority() {
        assertEquals(List.of(new SimpleGrantedAuthority("User")), accountService.authorities());
    }

    @Test
    void transfer_shouldUpdateBalancesAndSaveTransactions_whenHappyPath() {
        String fromUsername = "sender";
        String toUsername = "receiver";
        BigDecimal transferAmount = new BigDecimal("300000");

        Account fromAccount = new Account();
        fromAccount.setUsername(fromUsername);
        fromAccount.setBalance(new BigDecimal("1000000"));

        Account toAccount = new Account();
        toAccount.setUsername(toUsername);
        toAccount.setBalance(new BigDecimal("500000"));

        stubTransferAccount(fromUsername, fromAccount);
        stubTransferAccount(toUsername, toAccount);

        TransferResponse result = accountService.transfer(fromUsername, toUsername, transferAmount);

        assertEquals(toUsername, result.toUsername());
        assertEquals(transferAmount, result.transferredAmount());
        assertEquals(new BigDecimal("700000"), result.remainingBalance());
        assertEquals(new BigDecimal("700000"), fromAccount.getBalance());
        assertEquals(new BigDecimal("800000"), toAccount.getBalance());
        verify(accountRepo).findByIdWithLock(fromAccount.getId());
        verify(accountRepo).findByIdWithLock(toAccount.getId());
        verify(accountRepo).save(fromAccount);
        verify(accountRepo).save(toAccount);
        verify(transactionRepo).save(argThat(transaction ->
                transaction.getAmount().equals(transferAmount)
                        && transaction.getType() == TransactionType.TRANSFER_OUT
                        && transaction.getAccount() == fromAccount));
        verify(transactionRepo).save(argThat(transaction ->
                transaction.getAmount().equals(transferAmount)
                        && transaction.getType() == TransactionType.TRANSFER_IN
                        && transaction.getAccount() == toAccount));
        verify(accountRepo, times(2)).save(any(Account.class));
        verify(transactionRepo, times(2)).save(any(Transaction.class));
    }

    @Test
    void transfer_shouldSucceed_whenTransferringExactBalance() {
        Account sender = account("sender", "100000");
        Account receiver = account("receiver", "50000");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);

        TransferResponse response = accountService.transfer(
                "sender", "receiver", new BigDecimal("100000"));

        assertEquals(BigDecimal.ZERO, sender.getBalance());
        assertEquals(new BigDecimal("150000"), receiver.getBalance());
        assertEquals(BigDecimal.ZERO, response.remainingBalance());
        verify(accountRepo, times(2)).save(any(Account.class));
        verify(transactionRepo, times(2)).save(any(Transaction.class));
    }

    @Test
    void transfer_rejectsNonPositiveAmountsBeforeLoadingAccounts() {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class,
                () -> accountService.transfer("sender", "receiver", BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> accountService.transfer("sender", "receiver", null));
        verifyNoInteractions(accountRepo, transactionRepo);
    }

    @Test
    void moneyOperations_rejectAmountsWithMoreThanTwoDecimals() {
        BigDecimal tooPrecise = new BigDecimal("10.555");

        assertThrows(IllegalArgumentException.class,
                () -> accountService.deposit("sender", tooPrecise));
        assertThrows(IllegalArgumentException.class,
                () -> accountService.withdraw("sender", tooPrecise));
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> accountService.transfer("sender", "receiver", tooPrecise));
        assertEquals("Amount must have at most 2 decimal places", exception.getMessage());
        verifyNoInteractions(accountRepo, transactionRepo);
    }

    @Test
    void moneyOperations_acceptTrailingZerosBeyondTwoDecimals() {
        Account account = account("sender", "100");
        when(accountRepo.findByUsernameWithLock("sender")).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);

        // 10.5000 is numerically 10.50, so it must not be rejected.
        accountService.deposit("sender", new BigDecimal("10.5000"));

        assertEquals(0, new BigDecimal("110.50").compareTo(account.getBalance()));
    }

    @Test
    void transfer_recordsSharedReferenceCounterpartiesAndBalancesAfter() {
        Account sender = account("sender", "1000");
        Account receiver = account("receiver", "500");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);

        TransferResponse response = accountService.transfer("sender", "receiver", new BigDecimal("300"));

        var captor = org.mockito.ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepo, times(2)).save(captor.capture());
        Transaction debit = captor.getAllValues().get(0);
        Transaction credit = captor.getAllValues().get(1);

        assertEquals(TransactionType.TRANSFER_OUT, debit.getType());
        assertEquals("receiver", debit.getCounterpartyUsername());
        assertEquals(new BigDecimal("700"), debit.getBalanceAfter());

        assertEquals(TransactionType.TRANSFER_IN, credit.getType());
        assertEquals("sender", credit.getCounterpartyUsername());
        assertEquals(new BigDecimal("800"), credit.getBalanceAfter());

        // One reference for both legs, and it is the code returned to the user.
        assertNotNull(debit.getReferenceId());
        assertEquals(debit.getReferenceId(), credit.getReferenceId());
        assertEquals(debit.getReferenceId(), response.transactionId());
        assertEquals(debit.getDateTime(), credit.getDateTime());
        assertEquals(debit.getDateTime(), response.transactionTime());
    }

    @Test
    void transfer_locksAccountsInIdOrder_whateverCaseTheNamesAreTypedIn() {
        // The database resolves "BOB" and "bob" to the same id, so the lock order no longer depends on how
        // the name was typed (or on how Java and the collation compare case and accents).
        Account alice = account("alice", "1000");
        alice.setId(2L);
        Account bob = account("bob", "1000");
        bob.setId(1L);
        stubTransferAccount("alice", alice);
        stubTransferAccount("BOB", bob);
        stubTransferAccount("bob", bob);

        accountService.transfer("alice", "BOB", BigDecimal.ONE);
        accountService.transfer("bob", "alice", BigDecimal.ONE);

        var inOrder = inOrder(accountRepo);
        inOrder.verify(accountRepo).findByIdWithLock(1L);
        inOrder.verify(accountRepo).findByIdWithLock(2L);
        inOrder.verify(accountRepo).findByIdWithLock(1L);
        inOrder.verify(accountRepo).findByIdWithLock(2L);
    }

    @Test
    void transfer_rejectsWhenBothUsernamesResolveToTheSameAccount() {
        // A case-insensitive collation resolves "Bob" and "bob" to one row, i.e. one id.
        Account bob = account("bob", "100");
        stubTransferAccount("Bob", bob);
        stubTransferAccount("bob", bob);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer("bob", "Bob", BigDecimal.ONE));

        assertEquals("Cannot transfer to the same account", exception.getMessage());
        assertEquals(new BigDecimal("100"), bob.getBalance());
        verify(accountRepo, never()).findByIdWithLock(any());
        verify(accountRepo, never()).save(any(Account.class));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void depositAndWithdraw_recordBalanceAfter() {
        Account account = account("sender", "100");
        when(accountRepo.findByUsernameWithLock("sender")).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);

        accountService.deposit("sender", new BigDecimal("50"));
        accountService.withdraw("sender", new BigDecimal("30"));

        var captor = org.mockito.ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepo, times(2)).save(captor.capture());
        assertEquals(new BigDecimal("150"), captor.getAllValues().get(0).getBalanceAfter());
        assertEquals(new BigDecimal("120"), captor.getAllValues().get(1).getBalanceAfter());
    }

    @Test
    void transfer_throwsWhenSenderDoesNotExist() {
        when(accountRepo.findIdByUsername("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> accountService.transfer("missing", "receiver", BigDecimal.ONE));
        verify(accountRepo, never()).save(any(Account.class));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void transfer_throwsWhenReceiverDoesNotExist() {
        // Both ids are resolved before any lock, so a missing receiver locks nothing.
        stubTransferAccount("sender", account("sender", "100"));
        when(accountRepo.findIdByUsername("missing")).thenReturn(Optional.empty());

        UsernameNotFoundException exception = assertThrows(UsernameNotFoundException.class,
                () -> accountService.transfer("sender", "missing", BigDecimal.ONE));
        assertEquals("Receiving account does not exist", exception.getMessage());
        verify(accountRepo, never()).findByIdWithLock(any());
        verify(accountRepo, never()).save(any(Account.class));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void transfer_locksAccountsInIdOrder_regardlessOfDirection() {
        // Ids deliberately disagree with alphabetical order: the lock order follows the id.
        Account alice = account("alice", "1000");
        alice.setId(20L);
        Account bob = account("bob", "1000");
        bob.setId(10L);
        stubTransferAccount("alice", alice);
        stubTransferAccount("bob", bob);

        accountService.transfer("alice", "bob", BigDecimal.ONE);
        accountService.transfer("bob", "alice", BigDecimal.ONE);

        // Both directions must lock bob (id 10) before alice (id 20) so concurrent opposite
        // transfers cannot deadlock.
        var inOrder = inOrder(accountRepo);
        inOrder.verify(accountRepo).findByIdWithLock(10L);
        inOrder.verify(accountRepo).findByIdWithLock(20L);
        inOrder.verify(accountRepo).findByIdWithLock(10L);
        inOrder.verify(accountRepo).findByIdWithLock(20L);
        assertEquals(new BigDecimal("1000"), alice.getBalance());
        assertEquals(new BigDecimal("1000"), bob.getBalance());
    }

    @Test
    void transfer_throwsWhenAnAccountDisappearsBetweenLookupAndLock() {
        when(accountRepo.findIdByUsername("sender")).thenReturn(Optional.of(1L));
        when(accountRepo.findIdByUsername("receiver")).thenReturn(Optional.of(2L));
        when(accountRepo.findByIdWithLock(1L)).thenReturn(Optional.empty());

        UsernameNotFoundException senderGone = assertThrows(UsernameNotFoundException.class,
                () -> accountService.transfer("sender", "receiver", BigDecimal.ONE));
        assertEquals("Deposit account does not exist", senderGone.getMessage());

        when(accountRepo.findByIdWithLock(1L)).thenReturn(Optional.of(account("sender", "100")));
        when(accountRepo.findByIdWithLock(2L)).thenReturn(Optional.empty());
        UsernameNotFoundException receiverGone = assertThrows(UsernameNotFoundException.class,
                () -> accountService.transfer("sender", "receiver", BigDecimal.ONE));
        assertEquals("Receiving account does not exist", receiverGone.getMessage());
        verify(accountRepo, never()).save(any(Account.class));
        verifyNoInteractions(transactionRepo);
    }

    @Test
    void transfer_shouldThrowException_whenInsufficientFunds() {
        String fromUsername = "sender";
        String toUsername = "receiver";
        BigDecimal transferAmount = new BigDecimal("300000");

        Account fromAccount = new Account();
        fromAccount.setUsername(fromUsername);
        fromAccount.setBalance(new BigDecimal("100000"));

        Account toAccount = new Account();
        toAccount.setUsername(toUsername);
        toAccount.setBalance(new BigDecimal("500000"));

        stubTransferAccount(fromUsername, fromAccount);
        stubTransferAccount(toUsername, toAccount);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> accountService.transfer(fromUsername, toUsername, transferAmount)
        );

        assertEquals("Insufficient funds", exception.getMessage());
        assertEquals(new BigDecimal("100000"), fromAccount.getBalance());
        assertEquals(new BigDecimal("500000"), toAccount.getBalance());
        verify(accountRepo, never()).save(any(Account.class));
        verify(transactionRepo, never()).save(any(Transaction.class));
    }

    @Test
    void transfer_shouldThrowException_whenTransferringToSelf() {
        String username = "binhjeremy";

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer(username, username, BigDecimal.ONE));

        assertEquals("Cannot transfer to the same account", exception.getMessage());
        verifyNoInteractions(accountRepo, transactionRepo);
    }

    // ---------------------------------------------------------------- transfer limits

    @Test
    void transfer_rejectsAmountAbovePerTransactionLimit_beforeLockingAnything() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("1000000.01")));

        assertEquals("Transfer exceeds the per-transaction limit", exception.getMessage());
        verifyNoInteractions(accountRepo, transactionRepo);
        verify(auditService).recordIndependently(eq(AuditEventType.TRANSFER), eq("sender"),
                eq(AuditOutcome.FAILURE), argThat(details -> details.startsWith("Transfer exceeds the per-transaction")));
    }

    @Test
    void transfer_rejectsWhenDailyLimitWouldBeExceeded() {
        Account sender = account("sender", "5000000");
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(transactionRepo.sumAmountSince(eq(sender), eq(TransactionType.TRANSFER_OUT), any()))
                .thenReturn(new BigDecimal("1500000"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("500000.01")));

        assertEquals("Transfer exceeds the daily limit", exception.getMessage());
        assertEquals(new BigDecimal("5000000"), sender.getBalance());
        verify(transactionRepo, never()).save(any(Transaction.class));
        verify(auditService).recordIndependently(eq(AuditEventType.TRANSFER), eq("sender"),
                eq(AuditOutcome.FAILURE), argThat(details -> details.startsWith("Transfer exceeds the daily limit")));
    }

    @Test
    void transfer_allowsReachingTheDailyLimitExactly() {
        Account sender = account("sender", "5000000");
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(transactionRepo.sumAmountSince(eq(sender), eq(TransactionType.TRANSFER_OUT), any()))
                .thenReturn(new BigDecimal("1500000"));

        accountService.transfer("sender", "receiver", new BigDecimal("500000"));

        assertEquals(new BigDecimal("4500000"), sender.getBalance());
        verify(auditService).record(eq(AuditEventType.TRANSFER), eq("sender"), eq(AuditOutcome.SUCCESS), anyString());
    }

    @Test
    void transfer_auditsInsufficientFundsInItsOwnTransaction() {
        Account sender = account("sender", "10");
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);

        assertThrows(IllegalStateException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("20")));

        verify(auditService).recordIndependently(eq(AuditEventType.TRANSFER), eq("sender"),
                eq(AuditOutcome.FAILURE), argThat(details -> details.startsWith("Insufficient funds")));
        verify(auditService, never()).record(any(), any(), any(), any());
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    void transfer_withNewIdempotencyKey_storesTheKeyWithTheRequest() {
        Account sender = account("sender", "100");
        sender.setId(1L);
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1")).thenReturn(Optional.empty());

        TransferResponse response = accountService.transfer("sender", "receiver", new BigDecimal("30"), "key-1");

        var captor = org.mockito.ArgumentCaptor.forClass(IdempotencyRecord.class);
        verify(idempotencyRecordRepo).saveAndFlush(captor.capture());
        IdempotencyRecord saved = captor.getValue();
        assertEquals(sender, saved.getAccount());
        assertEquals("key-1", saved.getIdempotencyKey());
        assertEquals("receiver", saved.getToUsername());
        assertEquals(new BigDecimal("30"), saved.getAmount());
        assertEquals(response.transactionId(), saved.getReferenceId());
        assertEquals(response.transactionTime(), saved.getCreatedAt());
    }

    @Test
    void transfer_withoutIdempotencyKey_storesNoKey() {
        Account sender = account("sender", "100");
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);

        accountService.transfer("sender", "receiver", new BigDecimal("30"));

        verifyNoInteractions(idempotencyRecordRepo);
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_returnsOriginalResultWithoutMovingMoney() {
        Account sender = account("sender", "70");
        sender.setId(1L);
        Account receiver = account("receiver", "30");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1"))
                .thenReturn(Optional.of(idempotencyRecord(sender, "receiver", "30", "ref-1")));
        Transaction originalDebit = new Transaction(new BigDecimal("30"), TransactionType.TRANSFER_OUT,
                LocalDateTime.parse("2026-01-01T10:00:00"), sender);
        originalDebit.setCounterpartyUsername("receiver");
        originalDebit.setBalanceAfter(new BigDecimal("70"));
        when(transactionRepo.findByReferenceIdAndType("ref-1", TransactionType.TRANSFER_OUT))
                .thenReturn(Optional.of(originalDebit));

        TransferResponse response = accountService.transfer("sender", "receiver", new BigDecimal("30.00"), "key-1");

        assertEquals("ref-1", response.transactionId());
        assertEquals("receiver", response.toUsername());
        assertEquals(new BigDecimal("30"), response.transferredAmount());
        assertEquals(new BigDecimal("70"), response.remainingBalance());
        assertEquals(LocalDateTime.parse("2026-01-01T10:00:00"), response.transactionTime());
        assertEquals(new BigDecimal("70"), sender.getBalance());
        assertEquals(new BigDecimal("30"), receiver.getBalance());
        verify(accountRepo, never()).save(any(Account.class));
        verify(transactionRepo, never()).save(any(Transaction.class));
        verify(idempotencyRecordRepo, never()).saveAndFlush(any());
        verify(auditService).record(AuditEventType.TRANSFER_REPLAYED, "sender", AuditOutcome.SUCCESS, "ref=ref-1");
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_ignoresCurrentBalance() {
        // The original transfer emptied the account; the retry must still succeed with the original result.
        Account sender = account("sender", "0");
        sender.setId(1L);
        Account receiver = account("receiver", "100");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1"))
                .thenReturn(Optional.of(idempotencyRecord(sender, "receiver", "100", "ref-1")));
        Transaction originalDebit = new Transaction(new BigDecimal("100"), TransactionType.TRANSFER_OUT,
                LocalDateTime.now(), sender);
        when(transactionRepo.findByReferenceIdAndType("ref-1", TransactionType.TRANSFER_OUT))
                .thenReturn(Optional.of(originalDebit));

        TransferResponse response = accountService.transfer("sender", "receiver", new BigDecimal("100"), "key-1");

        assertEquals("ref-1", response.transactionId());
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_rejectsDifferentAmount() {
        Account sender = account("sender", "100");
        sender.setId(1L);
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1"))
                .thenReturn(Optional.of(idempotencyRecord(sender, "receiver", "30", "ref-1")));

        assertThrows(IdempotencyKeyReuseException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("31"), "key-1"));
        verify(transactionRepo, never()).save(any(Transaction.class));
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_rejectsDifferentRecipient() {
        Account sender = account("sender", "100");
        sender.setId(1L);
        Account other = account("other", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("other", other);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1"))
                .thenReturn(Optional.of(idempotencyRecord(sender, "receiver", "30", "ref-1")));

        assertThrows(IdempotencyKeyReuseException.class,
                () -> accountService.transfer("sender", "other", new BigDecimal("30"), "key-1"));
        verify(transactionRepo, never()).save(any(Transaction.class));
    }

    @Test
    void transfer_withRepeatedIdempotencyKey_failsLoudlyWhenOriginalTransferIsMissing() {
        Account sender = account("sender", "100");
        sender.setId(1L);
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.findByAccountIdAndIdempotencyKey(1L, "key-1"))
                .thenReturn(Optional.of(idempotencyRecord(sender, "receiver", "30", "ref-1")));
        when(transactionRepo.findByReferenceIdAndType("ref-1", TransactionType.TRANSFER_OUT))
                .thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("30"), "key-1"));
        assertEquals("Original transfer not found", exception.getMessage());
    }

    @Test
    void transfer_rollsBackWhenAnotherRequestStoredTheSameKeyFirst() {
        Account sender = account("sender", "100");
        Account receiver = account("receiver", "0");
        stubTransferAccount("sender", sender);
        stubTransferAccount("receiver", receiver);
        when(idempotencyRecordRepo.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> accountService.transfer("sender", "receiver", new BigDecimal("30"), "key-1"));
        assertEquals("A request with this Idempotency-Key is already being processed", exception.getMessage());
        verify(auditService, never()).record(eq(AuditEventType.TRANSFER), any(), any(), any());
    }

    // ---------------------------------------------------------------- token revocation and audit

    @Test
    void changePassword_revokesExistingTokensAndAudits() {
        Account account = account("user", "0");
        account.setPassword("old-encoded");
        account.setTokenVersion(4);
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("old", "old-encoded")).thenReturn(true);
        when(passwordEncoder.matches("new", "old-encoded")).thenReturn(false);
        when(passwordEncoder.encode("new")).thenReturn("new-encoded");

        accountService.changePassword("user", "old", "new");

        assertEquals(5, account.getTokenVersion());
        verify(auditService).record(AuditEventType.PASSWORD_CHANGED, "user", AuditOutcome.SUCCESS,
                "All existing sessions revoked");
    }

    @Test
    void changePassword_auditsWrongOldPasswordInItsOwnTransaction() {
        Account account = account("user", "0");
        account.setPassword("old-encoded");
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong", "old-encoded")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> accountService.changePassword("user", "wrong", "new"));

        assertEquals(0, account.getTokenVersion());
        verify(auditService).recordIndependently(AuditEventType.PASSWORD_CHANGED, "user", AuditOutcome.FAILURE,
                "Old password does not match");
    }

    @Test
    void revokeAllSessions_incrementsTokenVersionAndAudits() {
        Account account = account("user", "0");
        account.setTokenVersion(2);
        when(accountRepo.findByUsernameWithLock("user")).thenReturn(Optional.of(account));

        accountService.revokeAllSessions("user");

        assertEquals(3, account.getTokenVersion());
        verify(accountRepo).save(account);
        verify(auditService).record(AuditEventType.SESSIONS_REVOKED, "user", AuditOutcome.SUCCESS, null);
    }

    @Test
    void revokeAllSessions_throwsWhenUserDoesNotExist() {
        when(accountRepo.findByUsernameWithLock("missing")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> accountService.revokeAllSessions("missing"));
        verifyNoInteractions(auditService);
    }

    @Test
    void loadUserByUsername_copiesLockAndTokenVersion() {
        Account stored = account("user", "0");
        stored.setLockedUntil(LocalDateTime.now().plusMinutes(5));
        stored.setTokenVersion(9);
        when(accountRepo.findByUsername("user")).thenReturn(Optional.of(stored));

        Account principal = (Account) accountService.loadUserByUsername("user");

        assertEquals(9, principal.getTokenVersion());
        assertEquals(stored.getLockedUntil(), principal.getLockedUntil());
        assertFalse(principal.isAccountNonLocked());
    }

    @Test
    void moneyOperationsAndRegistration_areAuditedOnSuccess() {
        Account account = account("sender", "100");
        when(accountRepo.findByUsernameWithLock("sender")).thenReturn(Optional.of(account));
        when(accountRepo.save(account)).thenReturn(account);
        when(accountRepo.findByUsername("new-user")).thenReturn(Optional.empty());
        when(accountRepo.saveAndFlush(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        accountService.deposit("sender", new BigDecimal("10"));
        accountService.withdraw("sender", new BigDecimal("5"));
        accountService.registerAccount("new-user", "password");

        verify(auditService).record(eq(AuditEventType.DEPOSIT), eq("sender"), eq(AuditOutcome.SUCCESS),
                argThat(details -> details.startsWith("amount=10 ref=")));
        verify(auditService).record(eq(AuditEventType.WITHDRAW), eq("sender"), eq(AuditOutcome.SUCCESS),
                argThat(details -> details.startsWith("amount=5 ref=")));
        verify(auditService).record(AuditEventType.REGISTER, "new-user", AuditOutcome.SUCCESS, null);
    }

    @Test
    void withdraw_auditsInsufficientFundsInItsOwnTransaction() {
        Account account = account("sender", "1");
        when(accountRepo.findByUsernameWithLock("sender")).thenReturn(Optional.of(account));

        assertThrows(IllegalStateException.class, () -> accountService.withdraw("sender", new BigDecimal("5")));

        verify(auditService).recordIndependently(AuditEventType.WITHDRAW, "sender", AuditOutcome.FAILURE,
                "Insufficient funds, amount=5");
    }

    private long nextAccountId = 100;

    /** Makes {@code typedName} resolve to {@code account}'s id and that id lock-load {@code account}. */
    private void stubTransferAccount(String typedName, Account account) {
        if (account.getId() == null) {
            account.setId(nextAccountId++);
        }
        lenient().when(accountRepo.findIdByUsername(typedName)).thenReturn(Optional.of(account.getId()));
        lenient().when(accountRepo.findByIdWithLock(account.getId())).thenReturn(Optional.of(account));
    }

    private IdempotencyRecord idempotencyRecord(Account sender, String toUsername, String amount, String ref) {
        IdempotencyRecord record = new IdempotencyRecord();
        record.setAccount(sender);
        record.setIdempotencyKey("key-1");
        record.setToUsername(toUsername);
        record.setAmount(new BigDecimal(amount));
        record.setReferenceId(ref);
        return record;
    }

    private Account account(String username, String balance) {
        Account account = new Account();
        account.setUsername(username);
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
