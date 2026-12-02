-- =========================================
-- MIGRACIÓN V6: TOKENS FCM PARA REPARTIDORES
-- Almacena tokens de Firebase Cloud Messaging por dispositivo/navegador
-- =========================================

CREATE TABLE IF NOT EXISTS repartidor_fcm_tokens (
    id BIGSERIAL PRIMARY KEY,
    repartidor_id BIGINT NOT NULL REFERENCES repartidores(id) ON DELETE CASCADE,
    token VARCHAR(512) NOT NULL UNIQUE,
    dispositivo VARCHAR(150),
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    fecha_registro TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_repartidor_fcm_tokens_repartidor_activo
    ON repartidor_fcm_tokens(repartidor_id, activo);
