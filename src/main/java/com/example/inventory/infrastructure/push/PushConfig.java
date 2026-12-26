package com.example.inventory.infrastructure.push;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;

@Configuration
class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);
    private static final String PERMISSION = "https://www.googleapis.com/auth/firebase.messaging";

    /** A key that is named but cannot be used stops the start. Otherwise nobody would notice the missing messages. */
    @Bean
    PushSender pushSender(@Value("${push.fcm.service-account:}") String keyFile) {
        if (keyFile.isBlank()) {
            log.info("No key for Firebase, so push messages are only logged");
            return new LoggingPushSender();
        }
        ServiceAccountCredentials key = read(Path.of(keyFile));
        if (key.getProjectId() == null || key.getProjectId().isBlank()) {
            throw new IllegalStateException("The Firebase key in " + keyFile + " names no project");
        }
        GoogleCredentials account = key.createScoped(PERMISSION);
        return new FcmPushSender(
                URI.create("https://fcm.googleapis.com/v1/projects/" + key.getProjectId() + "/messages:send"), () -> {
                    account.refreshIfExpired();
                    return account.getAccessToken().getTokenValue();
                });
    }

    private static ServiceAccountCredentials read(Path keyFile) {
        try (InputStream content = Files.newInputStream(keyFile)) {
            return ServiceAccountCredentials.fromStream(content);
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Cannot use the Firebase key in " + keyFile, ex);
        }
    }
}
