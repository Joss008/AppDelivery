package com.delivery.backend.security;

import com.delivery.backend.entity.Repartidor;
import com.delivery.backend.entity.Usuario;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class JwtService {

    public static final String ISSUER = "appdelivery-backend";

    private final SecretKey secretKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs) {
        this.secretKey = resolverSecretKey(secret);
        this.expirationMs = expirationMs;
    }

    private static SecretKey resolverSecretKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET no puede estar vacío");
        }
        byte[] keyBytes;
        try {
            byte[] decoded = Decoders.BASE64.decode(secret.trim());
            keyBytes = decoded.length >= 32
                    ? decoded
                    : secret.trim().getBytes(StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            keyBytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET debe tener al menos 256 bits (32 bytes)");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String generarToken(Usuario usuario) {
        Date ahora = new Date();
        Date vencimiento = new Date(ahora.getTime() + expirationMs);
        int tv = usuario.getTokenVersion() != null ? usuario.getTokenVersion() : 0;

        return Jwts.builder()
                .issuer(ISSUER)
                .subject(usuario.getEmail())
                .claim("id", usuario.getId())
                .claim("nombre", usuario.getNombre())
                .claim("rol", usuario.getRol().getNombre())
                .claim("tv", tv)
                .issuedAt(ahora)
                .expiration(vencimiento)
                .signWith(secretKey)
                .compact();
    }

    public String generarTokenRepartidor(Repartidor repartidor) {
        Date ahora = new Date();
        Date vencimiento = new Date(ahora.getTime() + expirationMs);
        int tv = repartidor.getTokenVersion() != null ? repartidor.getTokenVersion() : 0;
        boolean pwdChange = Boolean.TRUE.equals(repartidor.getCambioPasswordObligatorio());

        return Jwts.builder()
                .issuer(ISSUER)
                .subject("repartidor:" + repartidor.getId())
                .claim("id", repartidor.getId())
                .claim("repartidorId", repartidor.getId())
                .claim("empresaId", repartidor.getEmpresa() != null ? repartidor.getEmpresa().getId() : null)
                .claim("nombre", repartidor.getNombre())
                .claim("rol", "REPARTIDOR")
                .claim("tv", tv)
                .claim("pwdChange", pwdChange)
                .issuedAt(ahora)
                .expiration(vencimiento)
                .signWith(secretKey)
                .compact();
    }

    public Claims validarToken(String token) {
        return parsearClaims(token);
    }

    public String extraerEmail(String token) {
        return parsearClaims(token).getSubject();
    }

    public boolean esValido(String token, String email) {
        try {
            Claims claims = parsearClaims(token);
            return email.equals(claims.getSubject()) && claims.getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    private Claims parsearClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
