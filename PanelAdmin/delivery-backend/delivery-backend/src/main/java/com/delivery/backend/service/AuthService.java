package com.delivery.backend.service;

import com.delivery.backend.dto.LoginRequest;
import com.delivery.backend.dto.LoginResponse;
import com.delivery.backend.dto.UsuarioResponse;
import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.UsuarioRepository;
import com.delivery.backend.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final EmpresaRepository empresaRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UsuarioRepository usuarioRepository,
            EmpresaRepository empresaRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {

        this.usuarioRepository = usuarioRepository;
        this.empresaRepository = empresaRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        String emailNormalizado = request.email().trim().toLowerCase();

        Usuario usuario = usuarioRepository.findByEmail(emailNormalizado)
                .or(() -> usuarioRepository.findByEmail(request.email().trim()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Credenciales inválidas"
                ));

        if (!passwordEncoder.matches(request.password(), usuario.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Credenciales inválidas"
            );
        }

        String rol = usuario.getRol().getNombre();

        if ("EMPRESA".equals(rol)) {
            Empresa empresa = empresaRepository.findByUsuarioId(usuario.getId())
                    .orElse(null);
            if (!Boolean.TRUE.equals(usuario.getActivo())
                    || empresa == null
                    || !Boolean.TRUE.equals(empresa.getActivo())) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        "Tu cuenta de empresa está pendiente de aprobación por el administrador o se encuentra inactiva"
                );
            }
        } else if (!Boolean.TRUE.equals(usuario.getActivo())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tu cuenta de usuario se encuentra inactiva"
            );
        }

        String token = jwtService.generarToken(usuario);

        return new LoginResponse(
                token,
                "Bearer",
                usuario.getEmail(),
                usuario.getNombre(),
                rol
        );
    }

    @Transactional(readOnly = true)
    public UsuarioResponse obtenerUsuarioActual() {
        Authentication authentication = SecurityContextHolder.getContext()
                .getAuthentication();

        if (authentication == null
                || !(authentication.getPrincipal() instanceof Usuario usuario)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "No autenticado"
            );
        }

        return new UsuarioResponse(
                usuario.getId(),
                usuario.getNombre(),
                usuario.getEmail(),
                usuario.getRol().getNombre()
        );
    }

    @Transactional
    public void logout() {
        Authentication authentication = SecurityContextHolder.getContext()
                .getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof Usuario actual) {
            usuarioRepository.findById(actual.getId()).ifPresent(entidad -> {
                int tv = entidad.getTokenVersion() != null ? entidad.getTokenVersion() : 0;
                entidad.setTokenVersion(tv + 1);
                usuarioRepository.save(entidad);
            });
        }
    }
}
