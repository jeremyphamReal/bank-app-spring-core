package binhjeremy.bankappspringcore.config;

import binhjeremy.bankappspringcore.models.DTO.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ApiResponseSecurityHandlersTest {

    private final ObjectMapper objectMapper = mock(ObjectMapper.class);
    private final ApiResponseSecurityHandlers handlers = new ApiResponseSecurityHandlers(objectMapper);

    @Test
    void authenticationFailureWritesApiResponseWithUnauthorizedStatus() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.commence(
                new MockHttpServletRequest(),
                response,
                new BadCredentialsException("invalid token")
        );

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        verifyResponse(401, "Chưa đăng nhập hoặc token không hợp lệ");
    }

    @Test
    void accessDeniedWritesApiResponseWithForbiddenStatus() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers.handle(
                new MockHttpServletRequest(),
                response,
                new AccessDeniedException("forbidden")
        );

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        verifyResponse(403, "Bạn không có quyền truy cập chức năng này");
    }

    private void verifyResponse(int expectedStatus, String expectedMessage) throws Exception {
        var responseCaptor = org.mockito.ArgumentCaptor.forClass(ApiResponse.class);
        verify(objectMapper).writeValue(any(OutputStream.class), responseCaptor.capture());
        ApiResponse<?> body = responseCaptor.getValue();
        assertThat(body.status()).isEqualTo(expectedStatus);
        assertThat(body.message()).isEqualTo(expectedMessage);
        assertThat(body.data()).isNull();
        assertThat(body.timestamp()).isNotNull();
    }
}
