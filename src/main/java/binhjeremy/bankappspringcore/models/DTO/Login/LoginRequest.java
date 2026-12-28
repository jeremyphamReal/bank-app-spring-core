package binhjeremy.bankappspringcore.models.DTO.Login;

import jakarta.validation.constraints.NotBlank;

public record  LoginRequest(
        @NotBlank(message = "Tên không được để trống")
        String username,
        @NotBlank(message = "Mật khẩu không được để trống")
        String password
) {
}
