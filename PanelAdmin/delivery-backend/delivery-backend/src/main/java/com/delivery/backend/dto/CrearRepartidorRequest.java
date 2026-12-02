package com.delivery.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CrearRepartidorRequest(
        Long empresaId,

        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
        String nombre,

        @NotBlank(message = "El DNI es obligatorio")
        @Pattern(regexp = "^[0-9A-Za-z-]{6,20}$", message = "El DNI debe contener entre 6 y 20 caracteres válidos")
        @Size(max = 20, message = "El DNI no puede superar 20 caracteres")
        String dni,

        @Size(max = 20, message = "El teléfono no puede superar 20 caracteres")
        String telefono,

        @Size(max = 72, message = "La contraseña no puede superar 72 caracteres")
        String password
) {
}
