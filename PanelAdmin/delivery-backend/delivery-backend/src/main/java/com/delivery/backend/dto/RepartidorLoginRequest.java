package com.delivery.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RepartidorLoginRequest(
        @NotBlank(message = "El teléfono o DNI es obligatorio")
        @Size(max = 30, message = "El identificador no puede superar 30 caracteres")
        String identificador,

        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 72, message = "La contraseña no puede superar 72 caracteres")
        String password
) {
}
