package com.delivery.backend.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.Nullable;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration
public class FirebaseConfig {

    private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

    @Value("${app.firebase.enabled:false}")
    private boolean firebaseEnabled;

    @Value("${app.firebase.credentials-path:}")
    private String credentialsPath;

    @Value("${app.firebase.credentials-json:}")
    private String credentialsJson;

    @Bean
    @Nullable
    public FirebaseMessaging firebaseMessaging() {
        if (!firebaseEnabled) {
            log.info("Firebase Cloud Messaging deshabilitado (app.firebase.enabled=false).");
            return null;
        }

        try {
            GoogleCredentials credentials = cargarCredenciales();
            if (credentials == null) {
                log.warn("Firebase habilitado pero sin credenciales configuradas "
                        + "(FIREBASE_CREDENTIALS_PATH o FIREBASE_CREDENTIALS_JSON). "
                        + "Las notificaciones push permanecerán inactivas.");
                return null;
            }

            FirebaseApp app = obtenerOInicializarApp(credentials);
            log.info("Firebase Cloud Messaging inicializado correctamente.");
            return FirebaseMessaging.getInstance(app);
        } catch (IOException e) {
            log.error("No se pudo inicializar Firebase Cloud Messaging: {}", e.getMessage());
            return null;
        }
    }

    private FirebaseApp obtenerOInicializarApp(GoogleCredentials credentials) {
        List<FirebaseApp> existentes = FirebaseApp.getApps();
        if (!existentes.isEmpty()) {
            return existentes.get(0);
        }

        FirebaseOptions options = FirebaseOptions.builder()
                .setCredentials(credentials)
                .build();
        return FirebaseApp.initializeApp(options);
    }

    @Nullable
    private GoogleCredentials cargarCredenciales() throws IOException {
        if (credentialsJson != null && !credentialsJson.isBlank()) {
            try (InputStream stream = new ByteArrayInputStream(
                    credentialsJson.getBytes(StandardCharsets.UTF_8))) {
                return GoogleCredentials.fromStream(stream);
            }
        }

        if (credentialsPath != null && !credentialsPath.isBlank()) {
            try (InputStream stream = new FileInputStream(credentialsPath)) {
                return GoogleCredentials.fromStream(stream);
            }
        }

        return null;
    }
}
