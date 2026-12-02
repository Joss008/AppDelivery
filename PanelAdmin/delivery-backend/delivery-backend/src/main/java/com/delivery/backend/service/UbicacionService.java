package com.delivery.backend.service;

import com.delivery.backend.dto.CrearUbicacionRequest;
import com.delivery.backend.dto.UbicacionResponse;
import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.EstadoPedido;
import com.delivery.backend.entity.EstadoRepartidor;
import com.delivery.backend.entity.Pedido;
import com.delivery.backend.entity.Repartidor;
import com.delivery.backend.entity.Ubicacion;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.PedidoRepository;
import com.delivery.backend.repository.RepartidorRepository;
import com.delivery.backend.repository.UbicacionRepository;
import com.delivery.backend.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class UbicacionService {

    private final UbicacionRepository ubicacionRepository;
    private final PedidoRepository pedidoRepository;
    private final RepartidorRepository repartidorRepository;
    private final EmpresaRepository empresaRepository;
    private final CurrentUser currentUser;

    public UbicacionService(UbicacionRepository ubicacionRepository,
                            PedidoRepository pedidoRepository,
                            RepartidorRepository repartidorRepository,
                            EmpresaRepository empresaRepository,
                            CurrentUser currentUser) {
        this.ubicacionRepository = ubicacionRepository;
        this.pedidoRepository = pedidoRepository;
        this.repartidorRepository = repartidorRepository;
        this.empresaRepository = empresaRepository;
        this.currentUser = currentUser;
    }

    @Transactional
    public UbicacionResponse crear(CrearUbicacionRequest request) {
        if (currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El administrador solo tiene permisos de supervisión en el seguimiento");
        }
        validarCoordenadas(request.latitud(), request.longitud());

        Pedido pedido = pedidoRepository.findByIdConEmpresaYRepartidor(request.pedidoId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Pedido no encontrado"));

        if (currentUser.esRepartidor()) {
            Repartidor actualRep = currentUser.getRepartidor();
            if (!actualRep.getId().equals(request.repartidorId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para registrar ubicaciones a nombre de otro repartidor");
            }
        } else {
            Long empresaId = empresaPropiaId();
            if (!pedido.getEmpresa().getId().equals(empresaId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para registrar ubicaciones en este pedido");
            }
        }

        if (pedido.getEstado() == EstadoPedido.ENTREGADO
                || pedido.getEstado() == EstadoPedido.CANCELADO
                || pedido.getEstado() == EstadoPedido.RECHAZADO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede registrar seguimiento en un pedido finalizado");
        }

        if (pedido.getRepartidor() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Debes asignar un repartidor al pedido desde el módulo de Pedidos antes de registrar puntos de ruta");
        }

        Repartidor repartidor = repartidorRepository
                .findByIdConEmpresa(request.repartidorId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Repartidor no encontrado"));

        if (repartidor.getEstado() == EstadoRepartidor.INACTIVO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede registrar seguimiento de un repartidor inactivo");
        }

        if (!pedido.getRepartidor().getId().equals(repartidor.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El pedido #" + pedido.getId() + " está asignado al repartidor "
                            + pedido.getRepartidor().getNombre()
                            + ". Selecciona al repartidor asignado.");
        }

        LocalDateTime ahora = LocalDateTime.now();

        Ubicacion ubicacion = new Ubicacion();
        ubicacion.setRepartidor(repartidor);
        ubicacion.setPedido(pedido);
        ubicacion.setLatitud(request.latitud());
        ubicacion.setLongitud(request.longitud());
        ubicacion.setFechaRegistro(ahora);

        ubicacion = ubicacionRepository.save(ubicacion);

        // Solo el propio repartidor autenticado puede actualizar su telemetría GPS global
        if (currentUser.esRepartidor()) {
            repartidor.setUltimaLatitud(request.latitud());
            repartidor.setUltimaLongitud(request.longitud());
            repartidor.setUltimaUbicacionFecha(ahora);
            repartidor.setGpsActivo(true);
            repartidorRepository.save(repartidor);
        }

        return toResponse(ubicacion);
    }

    @Transactional(readOnly = true)
    public List<UbicacionResponse> listar() {
        if (currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El módulo de seguimiento es exclusivo del rol EMPRESA");
        }

        if (currentUser.esRepartidor()) {
            Repartidor actualRep = currentUser.getRepartidor();
            return ubicacionRepository.findAllConRelaciones()
                    .stream()
                    .filter(u -> u.getRepartidor().getId().equals(actualRep.getId()))
                    .map(this::toResponse)
                    .toList();
        }

        Long empresaId = empresaPropiaId();
        return ubicacionRepository.findByEmpresaIdConRelaciones(empresaId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UbicacionResponse> listarPorPedido(Long pedidoId) {
        Pedido pedido = cargarPedidoConPermisos(pedidoId);
        return ubicacionRepository.findByPedidoIdConRelaciones(pedido.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UbicacionResponse> listarPorRepartidorYPedido(
            Long repartidorId, Long pedidoId) {
        cargarPedidoConPermisos(pedidoId);

        return ubicacionRepository
                .findByRepartidorIdAndPedidoId(repartidorId, pedidoId).stream()
                .map(this::toResponse)
                .toList();
    }

    public void validarCoordenadas(BigDecimal latitud, BigDecimal longitud) {
        if (latitud.compareTo(new BigDecimal("-90")) < 0
                || latitud.compareTo(new BigDecimal("90")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La latitud debe estar entre -90 y 90");
        }
        if (longitud.compareTo(new BigDecimal("-180")) < 0
                || longitud.compareTo(new BigDecimal("180")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La longitud debe estar entre -180 y 180");
        }
    }

    private Pedido cargarPedidoConPermisos(Long pedidoId) {
        Pedido pedido = pedidoRepository.findByIdConEmpresaYRepartidor(pedidoId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Pedido no encontrado"));

        if (currentUser.esRepartidor()) {
            Repartidor rep = currentUser.getRepartidor();
            if (pedido.getRepartidor() == null
                    || !pedido.getRepartidor().getId().equals(rep.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para acceder a este pedido");
            }
            return pedido;
        }

        if (currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El módulo de seguimiento es exclusivo del rol EMPRESA");
        }

        Long empresaId = empresaPropiaId();
        if (!pedido.getEmpresa().getId().equals(empresaId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tienes permisos para acceder a este pedido");
        }

        return pedido;
    }

    private Long empresaPropiaId() {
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

    public UbicacionResponse toResponse(Ubicacion ubicacion) {
        Repartidor repartidor = ubicacion.getRepartidor();
        Pedido pedido = ubicacion.getPedido();
        Empresa empresa = pedido.getEmpresa();
        return new UbicacionResponse(
                ubicacion.getId(),
                repartidor != null ? repartidor.getId() : null,
                repartidor != null ? repartidor.getNombre() : null,
                pedido != null ? pedido.getId() : null,
                empresa != null ? empresa.getId() : null,
                ubicacion.getLatitud(),
                ubicacion.getLongitud(),
                ubicacion.getFechaRegistro()
        );
    }
}
