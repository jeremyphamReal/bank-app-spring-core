package binhjeremy.bankappspringcore.models.DTO.response;

import binhjeremy.bankappspringcore.models.DTO.TransactionType;
import binhjeremy.bankappspringcore.models.Transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        Long id,
        String referenceId,
        BigDecimal amount,
        TransactionType type,
        LocalDateTime time,
        String counterpartyUsername,
        BigDecimal balanceAfter
) {
    public static TransactionResponse from(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getReferenceId(),
                transaction.getAmount(),
                transaction.getType(),
                transaction.getDateTime(),
                transaction.getCounterpartyUsername(),
                transaction.getBalanceAfter()
        );
    }
}
