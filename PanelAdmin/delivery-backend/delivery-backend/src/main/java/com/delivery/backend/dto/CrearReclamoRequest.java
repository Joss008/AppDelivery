package com.delivery.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CrearReclamoRequest(
        @NotNull(message = "El pedido es obligatorio")
        Long pedidoId,

        @NotBlank(message = "El motivo del reclamo es obligatorio")
        @Size(max = 150, message = "El motivo no puede superar 150 caracteres")
        String motivo,

        @NotBlank(message = "La descripción del reclamo es obligatoria")
        @Size(max = 1000, message = "La descripción no puede superar 1000 caracteres")
        String descripcion
) {
}
