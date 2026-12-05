package binhjeremy.bankappspringcore.models.DTO.response;

import binhjeremy.bankappspringcore.models.Account;

import java.math.BigDecimal;

public record AccountResponse(
        Long id,
        String username,
        BigDecimal balance
) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getUsername(), account.getBalance());
    }
}
