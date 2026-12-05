package binhjeremy.bankappspringcore.exception;

public class UsernameAlreadyExistsException extends RuntimeException {
    public UsernameAlreadyExistsException() {
        super("Tên đăng nhập đã tồn tại");
    }
}
