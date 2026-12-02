package com.delivery.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PwaFcmTokenRequest(
        @NotBlank(message = "El token FCM es obligatorio")
        @Size(max = 512, message = "El token FCM excede la longitud permitida")
        String token,

        @Size(max = 150, message = "El identificador de dispositivo excede los 150 caracteres")
        String dispositivo
) {
}
