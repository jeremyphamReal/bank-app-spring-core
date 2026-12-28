package binhjeremy.bankappspringcore.models;

public enum AuditEventType {
    REGISTER,
    LOGIN_SUCCESS,
    LOGIN_FAILED,
    LOGIN_BLOCKED,
    ACCOUNT_LOCKED,
    PASSWORD_CHANGED,
    SESSIONS_REVOKED,
    DEPOSIT,
    WITHDRAW,
    TRANSFER,
    TRANSFER_REPLAYED
}
