package com.example.inventory.infrastructure.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class PushConfigTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(PushConfig.class);

    @TempDir
    private Path folder;

    @Test
    void withoutAKeyMessagesAreOnlyLogged() {
        context.run(started -> assertThat(started).getBean(PushSender.class).isInstanceOf(LoggingPushSender.class));
        context.withPropertyValues("push.fcm.service-account=")
                .run(started -> assertThat(started).getBean(PushSender.class).isInstanceOf(LoggingPushSender.class));
    }

    @Test
    void withAKeyMessagesGoThroughGoogle() throws Exception {
        context.withPropertyValues("push.fcm.service-account=" + keyFile("\"project_id\": \"shop\","))
                .run(started -> assertThat(started).getBean(PushSender.class).isInstanceOf(FcmPushSender.class));
    }

    /** Better than a server that seems fine and never sends anything. */
    @Test
    void aKeyThatCannotBeUsedStopsTheStart() throws Exception {
        for (Path file : new Path[] { folder.resolve("missing.json"), Files.writeString(folder.resolve("x.json"), "{}"),
                keyFile("") }) {
            context.withPropertyValues("push.fcm.service-account=" + file)
                    .run(started -> assertThat(started).getFailure().rootCause()
                            .hasMessageNotContaining("PRIVATE KEY"));
        }
    }

    private Path keyFile(String projectId) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        String key = Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        return write(projectId, key);
    }

    private Path write(String projectId, String key) throws IOException {
        return Files.writeString(Files.createTempFile(folder, "key", ".json"), """
                {"type": "service_account", %s "client_id": "1", "client_email": "push@example.com",
                 "private_key_id": "1", "private_key": "-----BEGIN PRIVATE KEY-----\\n%s\\n-----END PRIVATE KEY-----\\n"}
                """.formatted(projectId, key));
    }
}
