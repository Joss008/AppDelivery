package com.delivery.backend.service;

import com.delivery.backend.dto.ActualizarRepartidorRequest;
import com.delivery.backend.dto.CambiarEstadoRepartidorRequest;
import com.delivery.backend.dto.CrearRepartidorRequest;
import com.delivery.backend.dto.RepartidorResponse;
import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.EstadoPedido;
import com.delivery.backend.entity.EstadoRepartidor;
import com.delivery.backend.entity.Pedido;
import com.delivery.backend.entity.Repartidor;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.PedidoRepository;
import com.delivery.backend.repository.RepartidorRepository;
import com.delivery.backend.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class RepartidorService {

    private final RepartidorRepository repartidorRepository;
    private final EmpresaRepository empresaRepository;
    private final PedidoRepository pedidoRepository;
    private final FcmService fcmService;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUser currentUser;

    public RepartidorService(RepartidorRepository repartidorRepository,
                             EmpresaRepository empresaRepository,
                             PedidoRepository pedidoRepository,
                             FcmService fcmService,
                             PasswordEncoder passwordEncoder,
                             CurrentUser currentUser) {
        this.repartidorRepository = repartidorRepository;
        this.empresaRepository = empresaRepository;
        this.pedidoRepository = pedidoRepository;
        this.fcmService = fcmService;
        this.passwordEncoder = passwordEncoder;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<RepartidorResponse> listar() {
        if (currentUser.esRepartidor()) {
            Repartidor actual = currentUser.getRepartidor();
            Repartidor recargado = repartidorRepository
                    .findByIdConEmpresa(actual.getId())
                    .orElse(actual);
            return List.of(toResponse(recargado));
        }

        List<Repartidor> todos = repartidorRepository.findAllConEmpresa();
        if (currentUser.esAdmin()) {
            return todos.stream()
                    .map(this::toResponse)
                    .toList();
        }

        // Vista restringida para EMPRESA: oculta DNI completo y solo expone GPS/teléfono
        // cuando el repartidor tiene una entrega activa con esta empresa
        Long empresaId = empresaPropiaId();
        Set<Long> repartidoresConEntregaActiva = obtenerRepartidoresActivosDeEmpresa(empresaId);
        return todos.stream()
                .map(rep -> toResponseParaEmpresa(
                        rep,
                        repartidoresConEntregaActiva.contains(rep.getId())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public RepartidorResponse obtenerPorId(Long id) {
        Repartidor repartidor = cargarConPermisos(id);
        if (currentUser.esAdmin() || currentUser.esRepartidor()) {
            return toResponse(repartidor);
        }
        Long empresaId = empresaPropiaId();
        boolean enEntregaConEmpresa = obtenerRepartidoresActivosDeEmpresa(empresaId)
                .contains(repartidor.getId());
        return toResponseParaEmpresa(repartidor, enEntregaConEmpresa);
    }

    @Transactional
    public RepartidorResponse crear(CrearRepartidorRequest request) {
        if (!currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo el administrador puede registrar repartidores en la plataforma");
        }

        String dniLimpio = request.dni().trim();
        if (repartidorRepository.existsByDni(dniLimpio)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe un repartidor registrado con ese DNI");
        }

        Empresa empresa = request.empresaId() != null
                ? empresaRepository.findById(request.empresaId()).orElse(null)
                : null;

        String rawPassword = (request.password() != null && !request.password().isBlank())
                ? request.password().trim()
                : dniLimpio;

        Repartidor repartidor = new Repartidor();
        repartidor.setEmpresa(empresa);
        repartidor.setNombre(request.nombre().trim());
        repartidor.setDni(dniLimpio);
        repartidor.setTelefono(request.telefono() != null ? request.telefono().trim() : null);
        repartidor.setPasswordHash(passwordEncoder.encode(rawPassword));
        repartidor.setEstado(EstadoRepartidor.DISPONIBLE);
        repartidor.setGpsActivo(false);
        repartidor.setTokenVersion(0);
        // Siempre exigir cambio obligatorio de contraseña en el primer inicio de sesión en la PWA
        repartidor.setCambioPasswordObligatorio(true);
        repartidor.setFechaRegistro(LocalDateTime.now());

        repartidor = repartidorRepository.save(repartidor);
        return toResponse(repartidor);
    }

    @Transactional
    public RepartidorResponse actualizar(Long id, ActualizarRepartidorRequest request) {
        if (!currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo el administrador puede editar repartidores");
        }
        Repartidor repartidor = cargarConPermisos(id);

        String dniLimpio = request.dni().trim();
        if (repartidorRepository.existsByDniAndIdNot(dniLimpio, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe un repartidor registrado con ese DNI");
        }

        repartidor.setNombre(request.nombre().trim());
        repartidor.setDni(dniLimpio);
        repartidor.setTelefono(request.telefono() != null ? request.telefono().trim() : null);

        if (request.password() != null && !request.password().isBlank()) {
            repartidor.setPasswordHash(passwordEncoder.encode(request.password().trim()));
            repartidor.setCambioPasswordObligatorio(true);
            int tv = repartidor.getTokenVersion() != null ? repartidor.getTokenVersion() : 0;
            repartidor.setTokenVersion(tv + 1);
        }

        repartidor = repartidorRepository.save(repartidor);
        return toResponse(repartidor);
    }

    @Transactional
    public RepartidorResponse cambiarEstado(Long id, CambiarEstadoRepartidorRequest request) {
        if (!currentUser.esAdmin() && !currentUser.esRepartidor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo el administrador o el propio repartidor pueden cambiar su estado");
        }
        Repartidor repartidor = cargarConPermisos(id);

        EstadoRepartidor nuevoEstado;
        try {
            nuevoEstado = EstadoRepartidor.valueOf(request.estado());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido");
        }

        if (currentUser.esRepartidor()) {
            if (nuevoEstado == EstadoRepartidor.INACTIVO) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Solo el administrador puede dar de baja una cuenta. Selecciona 'Fuera de turno' para pausar tu servicio.");
            }
            if (nuevoEstado == EstadoRepartidor.OCUPADO) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El estado OCUPADO se gestiona automáticamente al aceptar un pedido");
            }
            List<Pedido> activos = pedidoRepository.findActivosPorRepartidor(repartidor.getId());
            if (!activos.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No puedes cambiar a disponible o fuera de turno mientras tengas entregas en curso");
            }
            if (nuevoEstado == EstadoRepartidor.FUERA_DE_TURNO) {
                repartidor.setGpsActivo(false);
            }
        } else if (nuevoEstado == EstadoRepartidor.INACTIVO) {
            repartidor.setGpsActivo(false);
            int tv = repartidor.getTokenVersion() != null ? repartidor.getTokenVersion() : 0;
            repartidor.setTokenVersion(tv + 1);
            fcmService.desactivarToken(repartidor.getId(), null);
        }

        repartidor.setEstado(nuevoEstado);
        repartidor = repartidorRepository.save(repartidor);
        return toResponse(repartidor);
    }

    @Transactional
    public void eliminar(Long id) {
        if (!currentUser.esAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo el administrador puede dar de baja repartidores");
        }
        Repartidor repartidor = cargarConPermisos(id);
        repartidor.setEstado(EstadoRepartidor.INACTIVO);
        repartidor.setGpsActivo(false);
        int tv = repartidor.getTokenVersion() != null ? repartidor.getTokenVersion() : 0;
        repartidor.setTokenVersion(tv + 1);
        repartidorRepository.save(repartidor);
        fcmService.desactivarToken(repartidor.getId(), null);
    }

    private Repartidor cargarConPermisos(Long id) {
        Repartidor repartidor = repartidorRepository.findByIdConEmpresa(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Repartidor no encontrado"));

        if (currentUser.esRepartidor()) {
            Repartidor actual = currentUser.getRepartidor();
            if (!repartidor.getId().equals(actual.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para acceder a otro repartidor");
            }
        }

        return repartidor;
    }

    private Set<Long> obtenerRepartidoresActivosDeEmpresa(Long empresaId) {
        return pedidoRepository.findByEmpresaIdConRepartidor(empresaId).stream()
                .filter(p -> p.getRepartidor() != null && esEstadoEntregaActiva(p.getEstado()))
                .map(p -> p.getRepartidor().getId())
                .collect(Collectors.toSet());
    }

    private boolean esEstadoEntregaActiva(EstadoPedido estado) {
        return estado == EstadoPedido.ACEPTADO
                || estado == EstadoPedido.PREPARANDO
                || estado == EstadoPedido.LISTO
                || estado == EstadoPedido.EN_CAMINO;
    }

    private Long empresaPropiaId() {
        Usuario actual = currentUser.get();
        Empresa empresa = empresaRepository.findByUsuarioId(actual.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Empresa no encontrada"));
        if (!Boolean.TRUE.equals(empresa.getActivo())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tu empresa se encuentra pendiente de aprobación o desactivada");
        }
        return empresa.getId();
    }

    private String enmascararDni(String dni) {
        if (dni == null || dni.isBlank()) {
            return "****";
        }
        String limpio = dni.trim();
        if (limpio.length() <= 4) {
            return "****";
        }
        return "****" + limpio.substring(limpio.length() - 4);
    }

    public RepartidorResponse toResponse(Repartidor repartidor) {
        Empresa empresa = repartidor.getEmpresa();
        return new RepartidorResponse(
                repartidor.getId(),
                empresa != null ? empresa.getId() : null,
                empresa != null ? empresa.getNombreComercial() : null,
                repartidor.getNombre(),
                repartidor.getDni(),
                repartidor.getTelefono(),
                repartidor.getEstado().name(),
                repartidor.getFechaRegistro(),
                repartidor.getUltimaLatitud(),
                repartidor.getUltimaLongitud(),
                repartidor.getUltimaUbicacionFecha(),
                Boolean.TRUE.equals(repartidor.getGpsActivo()),
                Boolean.TRUE.equals(repartidor.getCambioPasswordObligatorio())
        );
    }

    private RepartidorResponse toResponseParaEmpresa(
            Repartidor repartidor,
            boolean conEntregaActivaEnEmpresa) {
        Empresa empresa = repartidor.getEmpresa();
        return new RepartidorResponse(
                repartidor.getId(),
                empresa != null ? empresa.getId() : null,
                empresa != null ? empresa.getNombreComercial() : null,
                repartidor.getNombre(),
                enmascararDni(repartidor.getDni()),
                conEntregaActivaEnEmpresa ? repartidor.getTelefono() : null,
                repartidor.getEstado().name(),
                repartidor.getFechaRegistro(),
                conEntregaActivaEnEmpresa ? repartidor.getUltimaLatitud() : null,
                conEntregaActivaEnEmpresa ? repartidor.getUltimaLongitud() : null,
                conEntregaActivaEnEmpresa ? repartidor.getUltimaUbicacionFecha() : null,
                conEntregaActivaEnEmpresa && Boolean.TRUE.equals(repartidor.getGpsActivo()),
                null
        );
    }
}
