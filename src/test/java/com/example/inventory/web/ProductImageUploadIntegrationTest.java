package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.TestPictures;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The size limit over a real connection. MockMvc skips it, and hides a server that hangs up while a file is sent. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/catalog-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProductImageUploadIntegrationTest {

    private static final int TEN_MB = 10 * 1024 * 1024;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${local.server.port}")
    private int port;

    @Test
    void aFileOfMoreThan10MbIsTooLarge() throws Exception {
        for (int size : new int[] { TEN_MB + 1, 3 * TEN_MB }) {
            HttpResponse<String> response = upload("admin", new byte[size]);

            assertThat(response.statusCode()).isEqualTo(413);
            assertThat(objectMapper.readTree(response.body()).get("status").asInt()).isEqualTo(413);
            assertThat(objectMapper.readTree(response.body()).get("message").asText()).contains("10 MB");
        }
    }

    /** 403 and not 413: the file was not looked at. */
    @Test
    void othersAreRefusedBeforeTheirFileIsRead() throws Exception {
        assertThat(upload("customer", new byte[3 * TEN_MB]).statusCode()).isEqualTo(403);
        assertThat(upload("warehouse", new byte[3 * TEN_MB]).statusCode()).isEqualTo(403);
    }

    @Test
    void aPhotoJustBelowTheLimitIsAccepted() throws Exception {
        BufferedImage noise = new BufferedImage(1850, 1850, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int y = 0; y < 1850; y++) {
            for (int x = 0; x < 1850; x++) {
                noise.setRGB(x, y, random.nextInt());
            }
        }
        byte[] photo = TestPictures.encode(noise, "png");
        assertThat(photo.length).isBetween(TEN_MB * 9 / 10, TEN_MB);

        assertThat(upload("admin", photo).statusCode()).isEqualTo(201);
    }

    @Test
    void aBrokenFormIsABadRequest() throws Exception {
        HttpResponse<String> response = send("admin", "multipart/form-data", "nothing".getBytes());

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(objectMapper.readTree(response.body()).get("status").asInt()).isEqualTo(400);
    }

    private HttpResponse<String> upload(String username, byte[] file) throws Exception {
        ByteArrayOutputStream form = new ByteArrayOutputStream();
        form.write(("--edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        form.write(file);
        form.write("\r\n--edge--\r\n".getBytes(StandardCharsets.US_ASCII));
        return send(username, "multipart/form-data; boundary=edge", form.toByteArray());
    }

    private HttpResponse<String> send(String username, String contentType, byte[] body) throws Exception {
        String token = TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
        HttpRequest request = HttpRequest
                .newBuilder(URI.create("http://localhost:" + port + "/api/inventory/products/LAMP/images"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
