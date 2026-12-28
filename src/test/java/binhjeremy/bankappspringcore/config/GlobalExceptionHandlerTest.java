package binhjeremy.bankappspringcore.config;

import binhjeremy.bankappspringcore.exception.UsernameAlreadyExistsException;
import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    @Test
    void duplicateUsernameReturnsConflictApiResponse() {
        var response = new GlobalExceptionHandler()
                .handleUsernameAlreadyExists(new UsernameAlreadyExistsException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ApiResponse<?> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(body.message()).isEqualTo("Tên đăng nhập đã tồn tại");
        assertThat(body.data()).isNull();
        assertThat(body.timestamp()).isNotNull();
    }

    @Test
    void illegalArgumentReturnsBadRequest() {
        var response = new GlobalExceptionHandler()
                .handleIllegalArgument(new IllegalArgumentException("Invalid amount"));

        assertApiError(response, HttpStatus.BAD_REQUEST, "Invalid amount");
    }

    @Test
    void usernameNotFoundReturnsNotFound() {
        var response = new GlobalExceptionHandler()
                .handleNotFound(new UsernameNotFoundException("missing"));

        assertApiError(response, HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên");
    }

    @Test
    void illegalStateReturnsConflict() {
        var response = new GlobalExceptionHandler()
                .handleIllegalState(new IllegalStateException("Insufficient funds"));

        assertApiError(response, HttpStatus.CONFLICT, "Insufficient funds");
    }

    private void assertApiError(
            org.springframework.http.ResponseEntity<ApiResponse<Void>> response,
            HttpStatus status,
            String message) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status.value());
        assertThat(response.getBody().message()).isEqualTo(message);
        assertThat(response.getBody().data()).isNull();
        assertThat(response.getBody().timestamp()).isNotNull();
    }
}
