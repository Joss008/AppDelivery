package com.delivery.backend.service;

import com.delivery.backend.dto.CambiarEstadoReclamoRequest;
import com.delivery.backend.dto.CrearReclamoRequest;
import com.delivery.backend.dto.ReclamoResponse;
import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.EstadoReclamo;
import com.delivery.backend.entity.Pedido;
import com.delivery.backend.entity.Reclamo;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.PedidoRepository;
import com.delivery.backend.repository.ReclamoRepository;
import com.delivery.backend.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class ReclamoService {

    private final ReclamoRepository reclamoRepository;
    private final PedidoRepository pedidoRepository;
    private final EmpresaRepository empresaRepository;
    private final CurrentUser currentUser;

    public ReclamoService(ReclamoRepository reclamoRepository,
                          PedidoRepository pedidoRepository,
                          EmpresaRepository empresaRepository,
                          CurrentUser currentUser) {
        this.reclamoRepository = reclamoRepository;
        this.pedidoRepository = pedidoRepository;
        this.empresaRepository = empresaRepository;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<ReclamoResponse> listar() {
        if (currentUser.esRepartidor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tienes permisos para consultar reclamos");
        }

        if (currentUser.esAdmin()) {
            return reclamoRepository.findAllConRelaciones().stream()
                    .map(this::toResponse)
                    .toList();
        }

        Long empresaId = empresaPropiaIdActiva();
        return reclamoRepository.findByEmpresaIdConRelaciones(empresaId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReclamoResponse obtenerPorId(Long id) {
        Reclamo reclamo = cargarReclamoConPermisos(id);
        return toResponse(reclamo);
    }

    @Transactional(readOnly = true)
    public List<ReclamoResponse> listarPorPedido(Long pedidoId) {
        if (currentUser.esRepartidor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tienes permisos para consultar reclamos");
        }

        Pedido pedido = pedidoRepository.findByIdConEmpresaYRepartidor(pedidoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Pedido no encontrado"));

        if (!currentUser.esAdmin()) {
            Long empresaId = empresaPropiaIdActiva();
            if (!pedido.getEmpresa().getId().equals(empresaId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para consultar reclamos de otra empresa");
            }
        }

        return reclamoRepository.findByPedidoIdConRelaciones(pedidoId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ReclamoResponse crear(CrearReclamoRequest request) {
        if (currentUser.esRepartidor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Un repartidor no puede registrar reclamos administrativos");
        }

        Usuario usuario = currentUser.get();
        Pedido pedido = pedidoRepository.findByIdConEmpresaYRepartidor(request.pedidoId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Pedido no encontrado"));

        Empresa empresa = pedido.getEmpresa();
        if (!currentUser.esAdmin()) {
            Long propiaId = empresaPropiaIdActiva();
            if (!empresa.getId().equals(propiaId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Solo puedes registrar reclamos sobre pedidos de tu propia empresa");
            }
        }

        Reclamo reclamo = new Reclamo();
        reclamo.setPedido(pedido);
        reclamo.setEmpresa(empresa);
        reclamo.setUsuario(usuario);
        reclamo.setMotivo(request.motivo().trim());
        reclamo.setDescripcion(request.descripcion().trim());
        reclamo.setEstado(EstadoReclamo.PENDIENTE);
        reclamo.setFechaCreacion(LocalDateTime.now());

        reclamo = reclamoRepository.save(reclamo);
        return toResponse(reclamo);
    }

    @Transactional
    public ReclamoResponse cambiarEstado(Long id, CambiarEstadoReclamoRequest request) {
        Reclamo reclamo = cargarReclamoConPermisos(id);

        EstadoReclamo nuevoEstado;
        try {
            nuevoEstado = EstadoReclamo.valueOf(request.estado());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Estado de reclamo inválido");
        }

        reclamo.setEstado(nuevoEstado);
        reclamo.setObservacion(
                request.observacion() != null && !request.observacion().isBlank()
                        ? request.observacion().trim()
                        : null
        );
        reclamo.setFechaActualizacion(LocalDateTime.now());

        reclamo = reclamoRepository.save(reclamo);
        return toResponse(reclamo);
    }

    private Reclamo cargarReclamoConPermisos(Long id) {
        if (currentUser.esRepartidor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tienes permisos para acceder a reclamos");
        }

        Reclamo reclamo = reclamoRepository.findByIdConRelaciones(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Reclamo no encontrado"));

        if (!currentUser.esAdmin()) {
            Long empresaId = empresaPropiaIdActiva();
            if (!reclamo.getEmpresa().getId().equals(empresaId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para acceder a este reclamo");
            }
        }

        return reclamo;
    }

    private Long empresaPropiaIdActiva() {
        Usuario actual = currentUser.get();
        Empresa empresa = empresaRepository.findByUsuarioId(actual.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Empresa no encontrada"));
        if (!Boolean.TRUE.equals(empresa.getActivo())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Tu empresa se encuentra pendiente de aprobación o desactivada");
        }
        return empresa.getId();
    }

    public ReclamoResponse toResponse(Reclamo reclamo) {
        return new ReclamoResponse(
                reclamo.getId(),
                reclamo.getPedido().getId(),
                reclamo.getEmpresa().getId(),
                reclamo.getMotivo(),
                reclamo.getDescripcion(),
                reclamo.getEstado().name(),
                reclamo.getObservacion(),
                reclamo.getFechaCreacion(),
                reclamo.getFechaActualizacion()
        );
    }
}
