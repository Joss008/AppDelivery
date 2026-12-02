package com.delivery.backend.dto;

import java.time.LocalDateTime;

public record ReclamoResponse(
        Long id,
        Long pedidoId,
        Long empresaId,
        String motivo,
        String descripcion,
        String estado,
        String observacion,
        LocalDateTime fechaCreacion,
        LocalDateTime fechaActualizacion
) {
}
