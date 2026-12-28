package binhjeremy.bankappspringcore.exception;

/** The Idempotency-Key was already used for a different transfer (other recipient or amount). */
public class IdempotencyKeyReuseException extends RuntimeException {
    public IdempotencyKeyReuseException() {
        super("Idempotency-Key đã được dùng cho một giao dịch khác");
    }
}
