package com.delivery.backend.repository;

import com.delivery.backend.entity.Reclamo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReclamoRepository extends JpaRepository<Reclamo, Long> {

    @Query("SELECT r FROM Reclamo r JOIN FETCH r.pedido JOIN FETCH r.empresa ORDER BY r.id DESC")
    List<Reclamo> findAllConRelaciones();

    @Query("SELECT r FROM Reclamo r JOIN FETCH r.pedido JOIN FETCH r.empresa "
            + "WHERE r.empresa.id = :empresaId ORDER BY r.id DESC")
    List<Reclamo> findByEmpresaIdConRelaciones(@Param("empresaId") Long empresaId);

    @Query("SELECT r FROM Reclamo r JOIN FETCH r.pedido JOIN FETCH r.empresa "
            + "WHERE r.pedido.id = :pedidoId ORDER BY r.id DESC")
    List<Reclamo> findByPedidoIdConRelaciones(@Param("pedidoId") Long pedidoId);

    @Query("SELECT r FROM Reclamo r JOIN FETCH r.pedido JOIN FETCH r.empresa WHERE r.id = :id")
    Optional<Reclamo> findByIdConRelaciones(@Param("id") Long id);
}
