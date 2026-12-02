-- =========================================
-- V7: REPARTIDORES INDEPENDIENTES (MODELO UBER)
-- Los repartidores pertenecen a la plataforma global y no a una empresa específica
-- =========================================

ALTER TABLE repartidores
    ALTER COLUMN empresa_id DROP NOT NULL;

DROP INDEX IF EXISTS uq_repartidores_empresa_dni;

CREATE UNIQUE INDEX IF NOT EXISTS uq_repartidores_dni
    ON repartidores(dni);
