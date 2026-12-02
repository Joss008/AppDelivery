package com.delivery.backend.service;

import com.delivery.backend.dto.ActualizarEmpresaRequest;
import com.delivery.backend.dto.CambiarEstadoRequest;
import com.delivery.backend.dto.EmpresaResponse;
import com.delivery.backend.dto.RegistroEmpresaRequest;
import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.Rol;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.UsuarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class EmpresaService {

    private static final String ROL_ADMIN = "ADMIN";
    private static final String ROL_EMPRESA = "EMPRESA";

    private final EmpresaRepository empresaRepository;
    private final UsuarioRepository usuarioRepository;
    private final RolService rolService;
    private final PasswordEncoder passwordEncoder;

    public EmpresaService(EmpresaRepository empresaRepository,
                          UsuarioRepository usuarioRepository,
                          RolService rolService,
                          PasswordEncoder passwordEncoder) {
        this.empresaRepository = empresaRepository;
        this.usuarioRepository = usuarioRepository;
        this.rolService = rolService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public EmpresaResponse registrar(RegistroEmpresaRequest request) {
        boolean creadoPorAdmin = false;
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Usuario actual) {
            if (!esAdmin(actual)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Una cuenta de empresa no puede registrar nuevas empresas");
            }
            creadoPorAdmin = true;
        } else if (authentication != null && !(authentication.getPrincipal() instanceof String)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tienes permisos para registrar empresas");
        }

        String emailNormalizado = request.getEmail().trim().toLowerCase();
        if (usuarioRepository.existsByEmail(emailNormalizado)
                || usuarioRepository.existsByEmail(request.getEmail().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El correo ya está registrado");
        }

        Rol rol = rolService.buscarPorNombre(ROL_EMPRESA);

        // Si se registra públicamente, nace inactiva hasta que un ADMIN la apruebe
        boolean activaInicialmente = creadoPorAdmin;

        Usuario usuario = new Usuario();
        usuario.setNombre(request.getNombre().trim());
        usuario.setEmail(emailNormalizado);
        usuario.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        usuario.setRol(rol);
        usuario.setActivo(activaInicialmente);
        usuario.setTokenVersion(0);
        usuario = usuarioRepository.save(usuario);

        Empresa empresa = new Empresa();
        empresa.setUsuario(usuario);
        empresa.setNombreComercial(request.getNombreComercial().trim());
        empresa.setDireccion(request.getDireccion() != null ? request.getDireccion().trim() : null);
        empresa.setTelefono(request.getTelefono() != null ? request.getTelefono().trim() : null);
        empresa.setActivo(activaInicialmente);
        empresa = empresaRepository.save(empresa);

        return toResponse(empresa);
    }

    @Transactional(readOnly = true)
    public List<EmpresaResponse> listarEmpresas() {
        Usuario actual = usuarioActual();

        if (esAdmin(actual)) {
            return empresaRepository.findAll().stream()
                    .map(this::toResponse)
                    .toList();
        }

        return empresaRepository.findByUsuarioId(actual.getId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public EmpresaResponse obtenerPorId(Long id) {
        Empresa empresa = cargarConPermisos(id);
        return toResponse(empresa);
    }

    @Transactional
    public EmpresaResponse actualizar(Long id, ActualizarEmpresaRequest request) {
        Empresa empresa = cargarConPermisos(id);

        empresa.setNombreComercial(request.nombreComercial().trim());
        empresa.setDireccion(request.direccion() != null ? request.direccion().trim() : null);
        empresa.setTelefono(request.telefono() != null ? request.telefono().trim() : null);

        empresa = empresaRepository.save(empresa);
        return toResponse(empresa);
    }

    @Transactional
    public EmpresaResponse cambiarEstado(Long id, CambiarEstadoRequest request) {
        Usuario actual = usuarioActual();
        if (!esAdmin(actual)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo un administrador puede cambiar el estado de una empresa");
        }

        Empresa empresa = empresaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Empresa no encontrada"));

        boolean nuevoEstado = Boolean.TRUE.equals(request.activo());
        empresa.setActivo(nuevoEstado);
        empresa = empresaRepository.save(empresa);

        Usuario usuarioEmpresa = empresa.getUsuario();
        if (usuarioEmpresa != null) {
            usuarioEmpresa.setActivo(nuevoEstado);
            if (!nuevoEstado) {
                int tv = usuarioEmpresa.getTokenVersion() != null
                        ? usuarioEmpresa.getTokenVersion()
                        : 0;
                usuarioEmpresa.setTokenVersion(tv + 1);
            }
            usuarioRepository.save(usuarioEmpresa);
        }

        return toResponse(empresa);
    }

    @Transactional(readOnly = true)
    public Empresa buscarPorUsuario(Long usuarioId) {
        return empresaRepository.findByUsuarioId(usuarioId)
                .orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Empresa no encontrada"));
    }

    private Empresa cargarConPermisos(Long id) {
        Empresa empresa = empresaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Empresa no encontrada"));

        Usuario actual = usuarioActual();
        if (!esAdmin(actual)) {
            Usuario dueno = empresa.getUsuario();
            if (dueno == null || !dueno.getId().equals(actual.getId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "No tienes permisos para acceder a esta empresa");
            }
        }

        return empresa;
    }

    private Usuario usuarioActual() {
        Authentication authentication = SecurityContextHolder.getContext()
                .getAuthentication();

        if (authentication == null
                || !(authentication.getPrincipal() instanceof Usuario usuario)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autenticado");
        }

        return usuario;
    }

    private boolean esAdmin(Usuario usuario) {
        return usuario.getRol() != null
                && ROL_ADMIN.equals(usuario.getRol().getNombre());
    }

    private EmpresaResponse toResponse(Empresa empresa) {
        Usuario usuario = empresa.getUsuario();
        return new EmpresaResponse(
                empresa.getId(),
                usuario != null ? usuario.getNombre() : null,
                usuario != null ? usuario.getEmail() : null,
                empresa.getNombreComercial(),
                empresa.getDireccion(),
                empresa.getTelefono(),
                empresa.getActivo()
        );
    }
}
