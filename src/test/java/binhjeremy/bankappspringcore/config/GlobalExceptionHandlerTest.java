package binhjeremy.bankappspringcore.config;

import binhjeremy.bankappspringcore.exception.UsernameAlreadyExistsException;
import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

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
}
