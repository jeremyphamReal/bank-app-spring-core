package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.models.Transaction;
import binhjeremy.bankappspringcore.repository.AccountRepo;
import binhjeremy.bankappspringcore.repository.TransactionRepo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Runs transfer() through the real Spring proxy and a real (H2) database to prove that
 * @Transactional rolls back the balance changes when a later step of the transfer fails.
 * Deliberately NOT annotated with @Transactional, so each service call commits or rolls
 * back on its own exactly as it does in production.
 */
@SpringBootTest
class AccountServiceTransferRollbackTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepo accountRepo;

    // Replaced so the second history insert (TRANSFER_IN) can be made to fail on demand.
    @MockitoBean
    private TransactionRepo transactionRepo;

    @BeforeEach
    void createAccounts() {
        accountRepo.save(account("rollback-sender", "1000"));
        accountRepo.save(account("rollback-receiver", "500"));
    }

    @AfterEach
    void cleanUp() {
        accountRepo.deleteAll();
    }

    @Test
    void transfer_rollsBackBothBalances_whenSavingHistoryFails() {
        when(transactionRepo.save(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction transaction = invocation.getArgument(0);
            if (transaction.getType() == TransactionType.TRANSFER_IN) {
                throw new IllegalStateException("Simulated failure while saving TRANSFER_IN");
            }
            return transaction;
        });

        assertThrows(IllegalStateException.class, () -> accountService.transfer(
                "rollback-sender", "rollback-receiver", new BigDecimal("300")));

        assertEquals(0, new BigDecimal("1000").compareTo(balanceOf("rollback-sender")));
        assertEquals(0, new BigDecimal("500").compareTo(balanceOf("rollback-receiver")));
    }

    @Test
    void transfer_commitsBothBalances_whenEverythingSucceeds() {
        when(transactionRepo.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        accountService.transfer("rollback-sender", "rollback-receiver", new BigDecimal("300"));

        assertEquals(0, new BigDecimal("700").compareTo(balanceOf("rollback-sender")));
        assertEquals(0, new BigDecimal("800").compareTo(balanceOf("rollback-receiver")));
    }

    private BigDecimal balanceOf(String username) {
        return accountRepo.findByUsername(username).orElseThrow().getBalance();
    }

    private Account account(String username, String balance) {
        Account account = new Account();
        account.setUsername(username);
        account.setPassword("not-used");
        account.setBalance(new BigDecimal(balance));
        return account;
    }
}
