package com.delivery.backend.security;

import com.delivery.backend.entity.Empresa;
import com.delivery.backend.entity.EstadoRepartidor;
import com.delivery.backend.entity.Repartidor;
import com.delivery.backend.entity.Usuario;
import com.delivery.backend.repository.EmpresaRepository;
import com.delivery.backend.repository.RepartidorRepository;
import com.delivery.backend.repository.UsuarioRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UsuarioRepository usuarioRepository;
    private final EmpresaRepository empresaRepository;
    private final RepartidorRepository repartidorRepository;

    public JwtAuthenticationFilter(
            JwtService jwtService,
            UsuarioRepository usuarioRepository,
            EmpresaRepository empresaRepository,
            RepartidorRepository repartidorRepository) {
        this.jwtService = jwtService;
        this.usuarioRepository = usuarioRepository;
        this.empresaRepository = empresaRepository;
        this.repartidorRepository = repartidorRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String authorization = request.getHeader("Authorization");

        if (authorization == null || !authorization.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String token = authorization.substring(7);
            Claims claims = jwtService.validarToken(token);
            String rolClaim = claims.get("rol", String.class);
            Number tokenVersionClaim = claims.get("tv", Number.class);
            int tokenTv = tokenVersionClaim != null ? tokenVersionClaim.intValue() : 0;

            if ("REPARTIDOR".equals(rolClaim)) {
                Number repIdNum = claims.get("repartidorId", Number.class);
                Long repartidorId = repIdNum != null
                        ? repIdNum.longValue()
                        : extraerRepartidorIdDeSubject(claims.getSubject());

                if (repartidorId != null) {
                    Repartidor repartidor = repartidorRepository
                            .findByIdConEmpresa(repartidorId)
                            .orElse(null);

                    int entityTv = repartidor != null && repartidor.getTokenVersion() != null
                            ? repartidor.getTokenVersion()
                            : 0;

                    boolean empresaAsociadaActiva = repartidor != null
                            && (repartidor.getEmpresa() == null
                            || Boolean.TRUE.equals(repartidor.getEmpresa().getActivo()));

                    if (repartidor != null
                            && repartidor.getEstado() != EstadoRepartidor.INACTIVO
                            && empresaAsociadaActiva
                            && Objects.equals(entityTv, tokenTv)) {

                        if (Boolean.TRUE.equals(repartidor.getCambioPasswordObligatorio())
                                && !esRutaPermitidaCambioPassword(request)) {
                            SecurityContextHolder.clearContext();
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter().write(
                                    "{\"status\":403,\"error\":\"Cambio de contraseña requerido\","
                                            + "\"code\":\"PASSWORD_CHANGE_REQUIRED\","
                                            + "\"message\":\"Debes actualizar tu contraseña inicial antes de continuar operando en la PWA.\"}"
                            );
                            return;
                        }

                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(
                                        repartidor,
                                        null,
                                        List.of(new SimpleGrantedAuthority("ROLE_REPARTIDOR"))
                                );

                        SecurityContextHolder.getContext()
                                .setAuthentication(authentication);
                    }
                }
            } else {
                String email = claims.getSubject();

                Usuario usuario = usuarioRepository.findByEmail(email)
                        .orElse(null);

                int entityTv = usuario != null && usuario.getTokenVersion() != null
                        ? usuario.getTokenVersion()
                        : 0;

                if (usuario != null
                        && Boolean.TRUE.equals(usuario.getActivo())
                        && Objects.equals(entityTv, tokenTv)) {

                    String rol = usuario.getRol().getNombre();

                    if ("EMPRESA".equals(rol)) {
                        Empresa empresa = empresaRepository
                                .findByUsuarioId(usuario.getId())
                                .orElse(null);
                        if (empresa == null || !Boolean.TRUE.equals(empresa.getActivo())) {
                            SecurityContextHolder.clearContext();
                            filterChain.doFilter(request, response);
                            return;
                        }
                    }

                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                    usuario,
                                    null,
                                    List.of(new SimpleGrantedAuthority("ROLE_" + rol))
                            );

                    SecurityContextHolder.getContext()
                            .setAuthentication(authentication);
                }
            }

        } catch (Exception e) {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }

    private boolean esRutaPermitidaCambioPassword(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (HttpMethod.OPTIONS.matches(method)) {
            return true;
        }
        if ("/api/v1/pwa/auth/me".equals(path) && HttpMethod.GET.matches(method)) {
            return true;
        }
        if ("/api/v1/pwa/auth/cambiar-password".equals(path)
                && (HttpMethod.POST.matches(method) || HttpMethod.PATCH.matches(method))) {
            return true;
        }
        if ("/api/v1/pwa/auth/logout".equals(path) && HttpMethod.POST.matches(method)) {
            return true;
        }
        return "/api/v1/pwa/fcm/token".equals(path) && HttpMethod.DELETE.matches(method);
    }

    private Long extraerRepartidorIdDeSubject(String subject) {
        if (subject != null && subject.startsWith("repartidor:")) {
            try {
                return Long.parseLong(subject.substring("repartidor:".length()));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
