package com.delivery.backend.repository;

import com.delivery.backend.entity.EstadoRepartidor;
import com.delivery.backend.entity.RepartidorFcmToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RepartidorFcmTokenRepository extends JpaRepository<RepartidorFcmToken, Long> {

    Optional<RepartidorFcmToken> findByToken(String token);

    List<RepartidorFcmToken> findByRepartidorIdAndActivoTrue(Long repartidorId);

    @Query("SELECT t FROM RepartidorFcmToken t "
            + "WHERE t.activo = true "
            + "AND t.repartidor.estado IN :estados")
    List<RepartidorFcmToken> findActivosPorEstados(
            @Param("estados") List<EstadoRepartidor> estados);

    @Modifying
    @Query("UPDATE RepartidorFcmToken t SET t.activo = false, t.fechaActualizacion = :ahora "
            + "WHERE t.repartidor.id = :repartidorId AND t.activo = true")
    int desactivarTodosPorRepartidor(
            @Param("repartidorId") Long repartidorId,
            @Param("ahora") LocalDateTime ahora);
}
