package binhjeremy.bankappspringcore.service;

import binhjeremy.bankappspringcore.exception.UsernameAlreadyExistsException;
import binhjeremy.bankappspringcore.models.Account;
import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.models.DTO.response.AccountResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransactionResponse;
import binhjeremy.bankappspringcore.models.DTO.response.TransferResponse;
import binhjeremy.bankappspringcore.models.Transaction;
import binhjeremy.bankappspringcore.repository.AccountRepo;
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
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;

@Service
public class AccountService implements UserDetailsService {
    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    private AccountRepo accountRepo;

    @Autowired
    private TransactionRepo transactionRepo;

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
    public Account registerAccount(String username, String password) {
        if (accountRepo.findByUsername(username).isPresent()) {
            throw new UsernameAlreadyExistsException();
        }
        Account account = new Account();
        account.setUsername(username);
        account.setPassword(passwordEncoder.encode(password));
        account.setBalance(BigDecimal.ZERO);
        try {
            // The unique database constraint also catches concurrent registrations after the existence check.
            return accountRepo.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            throw new UsernameAlreadyExistsException();
        }
    }

    public void changePassword(String username, String oldPassword, String newPassword) {
        Account account = accountRepo.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Username not found"));
        if(!passwordEncoder.matches(oldPassword, account.getPassword())){
            throw new IllegalArgumentException("Old password does not match");
        }
        if(passwordEncoder.matches(newPassword, account.getPassword())){
            throw new IllegalArgumentException("New password does not match old password");
        }
        account.setPassword(passwordEncoder.encode(newPassword));
        accountRepo.save(account);
    }

    @Transactional
    public AccountResponse deposit(String username, BigDecimal amount) {

        Account account = findAccountWithLock(username);
        account.setBalance(account.getBalance().add(amount));

        Transaction transaction = new Transaction(
                amount, TransactionType.DEPOSIT, LocalDateTime.now(), account
        );

        transactionRepo.save(transaction);

        return AccountResponse.from(accountRepo.save(account));
    }

    @Transactional
    public AccountResponse withdraw(String username, BigDecimal amount) {
        Account account = findAccountWithLock(username);
        if(account.getBalance().compareTo(amount) < 0){
            throw new IllegalStateException("Insufficient funds");
        }
        account.setBalance(account.getBalance().subtract(amount));

        Transaction transaction = new Transaction(
                amount, TransactionType.WITHDRAW, LocalDateTime.now(), account
        );
        transactionRepo.save(transaction);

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
        if(account == null){
            throw new UsernameNotFoundException("Username not found");
        }
        return new Account(account.getId(),
                account.getUsername(),
                account.getPassword(),
                account.getBalance(),
                account.getTransactions(),
                authorities());
    }
    public Collection<? extends GrantedAuthority> authorities() {
        return Arrays.asList(new SimpleGrantedAuthority("User"));
    }

    @Transactional
    public TransferResponse transfer(String fromUsername, String toUsername, BigDecimal amount) {
        Account fromAccount = accountRepo.findByUsernameWithLock(fromUsername)
                .orElseThrow(() -> new UsernameNotFoundException("Deposit account does not exist"));

        Account toAccount = accountRepo.findByUsernameWithLock(toUsername)
                .orElseThrow(() -> new UsernameNotFoundException("Receiving account does not exist"));

        if(fromAccount.getBalance().compareTo(amount) < 0){
            throw new IllegalStateException("Insufficient funds");
        }
        fromAccount.setBalance(fromAccount.getBalance().subtract(amount));
        toAccount.setBalance(toAccount.getBalance().add(amount));

        accountRepo.save(fromAccount);
        accountRepo.save(toAccount);

        Transaction debitTransaction = new Transaction(
                amount, TransactionType.TRANSFER_OUT, LocalDateTime.now(), fromAccount
        );
        transactionRepo.save(debitTransaction);

        Transaction creditTransaction = new Transaction(
                amount, TransactionType.TRANSFER_IN, LocalDateTime.now(), toAccount
        );
        transactionRepo.save(creditTransaction);

        return new TransferResponse(
                "TXN" + System.currentTimeMillis(),
                toUsername,
                amount,
                fromAccount.getBalance(),
                LocalDateTime.now()
        );
    }
}
