package com.delivery.backend.service;

import java.math.BigDecimal;

public record PedidoNotificacionEvent(
        Long pedidoId,
        Long empresaId,
        Long repartidorId,
        String nombreCliente,
        String direccionEntrega,
        BigDecimal importe
) {
}
