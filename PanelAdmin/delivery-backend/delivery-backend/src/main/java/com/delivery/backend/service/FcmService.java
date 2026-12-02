package com.delivery.backend.service;

import com.delivery.backend.entity.EstadoRepartidor;
import com.delivery.backend.entity.Repartidor;
import com.delivery.backend.entity.RepartidorFcmToken;
import com.delivery.backend.repository.RepartidorFcmTokenRepository;
import com.delivery.backend.repository.RepartidorRepository;
import com.google.firebase.messaging.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class FcmService {

    private static final Logger log = LoggerFactory.getLogger(FcmService.class);
    private static final int FCM_BATCH_SIZE = 500;

    private final RepartidorFcmTokenRepository tokenRepository;
    private final RepartidorRepository repartidorRepository;
    private final ObjectProvider<FirebaseMessaging> firebaseMessagingProvider;

    public FcmService(RepartidorFcmTokenRepository tokenRepository,
                      RepartidorRepository repartidorRepository,
                      ObjectProvider<FirebaseMessaging> firebaseMessagingProvider) {
        this.tokenRepository = tokenRepository;
        this.repartidorRepository = repartidorRepository;
        this.firebaseMessagingProvider = firebaseMessagingProvider;
    }

    @Transactional
    public void registrarToken(Long repartidorId, String tokenValue, String dispositivo) {
        Repartidor repartidor = repartidorRepository.findById(repartidorId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Repartidor no encontrado"));

        LocalDateTime ahora = LocalDateTime.now();
        RepartidorFcmToken registro = tokenRepository.findByToken(tokenValue)
                .orElseGet(() -> {
                    RepartidorFcmToken nuevo = new RepartidorFcmToken();
                    nuevo.setToken(tokenValue);
                    nuevo.setFechaRegistro(ahora);
                    return nuevo;
                });

        registro.setRepartidor(repartidor);
        registro.setDispositivo(dispositivo != null && !dispositivo.isBlank()
                ? dispositivo.trim()
                : registro.getDispositivo());
        registro.setActivo(true);
        registro.setFechaActualizacion(ahora);
        tokenRepository.save(registro);
    }

    @Transactional
    public void desactivarToken(Long repartidorId, String tokenValue) {
        LocalDateTime ahora = LocalDateTime.now();
        if (tokenValue == null || tokenValue.isBlank()) {
            tokenRepository.desactivarTodosPorRepartidor(repartidorId, ahora);
            return;
        }

        tokenRepository.findByToken(tokenValue).ifPresent(registro -> {
            if (registro.getRepartidor().getId().equals(repartidorId)) {
                registro.setActivo(false);
                registro.setFechaActualizacion(ahora);
                tokenRepository.save(registro);
            }
        });
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPedidoNotificacion(PedidoNotificacionEvent event) {
        FirebaseMessaging messaging = firebaseMessagingProvider.getIfAvailable();
        if (messaging == null) {
            return;
        }

        List<RepartidorFcmToken> destinatarios = event.repartidorId() != null
                ? tokenRepository.findByRepartidorIdAndActivoTrue(event.repartidorId())
                : tokenRepository.findActivosPorEstados(
                        List.of(EstadoRepartidor.DISPONIBLE));

        if (destinatarios.isEmpty()) {
            return;
        }

        boolean asignadoDirecto = event.repartidorId() != null;
        String titulo = asignadoDirecto
                ? "Nuevo pedido asignado #" + event.pedidoId()
                : "Nuevo pedido disponible #" + event.pedidoId();

        String importeTexto = event.importe() != null
                ? String.format("S/ %.2f", event.importe())
                : "S/ 0.00";

        String cuerpo = asignadoDirecto
                ? String.format("%s · %s (%s)", event.nombreCliente(), event.direccionEntrega(), importeTexto)
                : String.format("Entrega en %s (%s)", event.direccionEntrega(), importeTexto);

        Map<String, String> data = Map.of(
                "pedidoId", String.valueOf(event.pedidoId()),
                "tipo", asignadoDirecto ? "PEDIDO_ASIGNADO" : "PEDIDO_DISPONIBLE",
                "direccion", event.direccionEntrega() != null ? event.direccionEntrega() : "",
                "importe", event.importe() != null ? event.importe().toPlainString() : BigDecimal.ZERO.toPlainString(),
                "url", "/solicitudes/" + event.pedidoId()
        );

        enviarEnLotes(messaging, destinatarios, titulo, cuerpo, data);
    }

    private void enviarEnLotes(FirebaseMessaging messaging,
                               List<RepartidorFcmToken> destinatarios,
                               String titulo,
                               String cuerpo,
                               Map<String, String> data) {
        List<RepartidorFcmToken> tokensInvalidos = new ArrayList<>();

        for (int i = 0; i < destinatarios.size(); i += FCM_BATCH_SIZE) {
            List<RepartidorFcmToken> lote = destinatarios.subList(
                    i, Math.min(i + FCM_BATCH_SIZE, destinatarios.size()));
            List<String> tokens = lote.stream().map(RepartidorFcmToken::getToken).toList();

            MulticastMessage message = MulticastMessage.builder()
                    .addAllTokens(tokens)
                    .setNotification(Notification.builder()
                            .setTitle(titulo)
                            .setBody(cuerpo)
                            .build())
                    .putAllData(data)
                    .setWebpushConfig(WebpushConfig.builder()
                            .setFcmOptions(WebpushFcmOptions.builder()
                                    .setLink(data.get("url"))
                                    .build())
                            .build())
                    .build();

            try {
                BatchResponse response = messaging.sendEachForMulticast(message);
                if (response.getFailureCount() > 0) {
                    List<SendResponse> responses = response.getResponses();
                    for (int j = 0; j < responses.size(); j++) {
                        SendResponse sendResponse = responses.get(j);
                        if (!sendResponse.isSuccessful() && sendResponse.getException() != null) {
                            MessagingErrorCode code = sendResponse.getException().getMessagingErrorCode();
                            if (code == MessagingErrorCode.UNREGISTERED
                                    || code == MessagingErrorCode.INVALID_ARGUMENT) {
                                tokensInvalidos.add(lote.get(j));
                            } else {
                                log.warn("Error enviando FCM a token {}: {}",
                                        lote.get(j).getId(), code);
                            }
                        }
                    }
                }
            } catch (FirebaseMessagingException e) {
                log.error("Fallo al enviar lote FCM: {}", e.getMessage());
            }
        }

        if (!tokensInvalidos.isEmpty()) {
            LocalDateTime ahora = LocalDateTime.now();
            tokensInvalidos.forEach(t -> {
                t.setActivo(false);
                t.setFechaActualizacion(ahora);
            });
            tokenRepository.saveAll(tokensInvalidos);
            log.info("Desactivados {} tokens FCM inválidos o expirados.", tokensInvalidos.size());
        }
    }
}
