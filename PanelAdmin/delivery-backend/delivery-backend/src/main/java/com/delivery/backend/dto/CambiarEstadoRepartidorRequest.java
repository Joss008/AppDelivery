package com.delivery.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CambiarEstadoRepartidorRequest(
        @NotNull(message = "El estado es obligatorio")
        @Pattern(regexp = "DISPONIBLE|OCUPADO|FUERA_DE_TURNO|INACTIVO",
                message = "Estado inválido. Use DISPONIBLE, OCUPADO, FUERA_DE_TURNO o INACTIVO")
        String estado
) {
}
