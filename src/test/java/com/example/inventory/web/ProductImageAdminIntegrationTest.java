package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.example.inventory.TestPictures;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;

/** What admins do with photos. LAMP and CHAIR exist and have no photos at the start. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/catalog-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProductImageAdminIntegrationTest {

    private static final String LAMP = "/api/inventory/products/LAMP/images";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductImageRepository images;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private HikariDataSource pool;

    private String admin;

    @BeforeEach
    void signIn() throws Exception {
        admin = bearer("admin");
    }

    @Test
    void anAddedPhotoComesLastAndCanBeOpened() throws Exception {
        String first = add();

        JsonNode second = json(upload(LAMP, TestPictures.png(900, 600, Color.GREEN)).andExpect(status().isCreated()));

        assertThat(photosOfLamp()).containsExactly(first, second.get("id").asText());
        assertThat(second.get("smallUrl").asText()).isEqualTo("/images/" + second.get("id").asText() + "/small");
        byte[] large = mockMvc.perform(get("/api" + second.get("largeUrl").asText())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(TestPictures.decode(large).getWidth()).isEqualTo(900);
    }

    @Test
    void theFirstPhotoOfANewOrderIsTheCover() throws Exception {
        String a = add();
        String b = add();
        String c = add();

        reorder("\"" + c + "\",\"" + a + "\",\"" + b + "\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(c))
                .andExpect(jsonPath("$[0].smallUrl").value("/images/" + c + "/small"))
                .andExpect(jsonPath("$.length()").value(3));

        assertThat(photosOfLamp()).containsExactly(c, a, b);
    }

    @Test
    void aDeletedPhotoIsGoneInBothSizes() throws Exception {
        String a = add();
        String b = add();

        mockMvc.perform(delete(LAMP + "/" + a).header("Authorization", admin)).andExpect(status().isNoContent());

        assertThat(photosOfLamp()).containsExactly(b);
        mockMvc.perform(get("/api/images/" + a + "/small")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/images/" + a + "/large")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/images/" + b + "/large")).andExpect(status().isOk());
        mockMvc.perform(delete(LAMP + "/" + a).header("Authorization", admin)).andExpect(status().isNotFound());
    }

    @Test
    void aPhotoIsOnlyDeletedThroughItsOwnProduct() throws Exception {
        String photo = add();

        mockMvc.perform(delete("/api/inventory/products/CHAIR/images/" + photo).header("Authorization", admin))
                .andExpect(status().isNotFound());

        assertThat(photosOfLamp()).containsExactly(photo);
    }

    @Test
    void aSixthPhotoIsRefused() throws Exception {
        images.save(new ProductImages("LAMP", List.of("1", "2", "3", "4", "5")));

        upload(LAMP, TestPictures.jpeg(10, 10)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("at most 5 photos")));
    }

    @Test
    void unusableFilesAreRefused() throws Exception {
        upload(LAMP, "no picture".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("JPEG or PNG")));
        upload(LAMP, new byte[0]).andExpect(status().isBadRequest());
        upload(LAMP, TestPictures.pngHeader(5001, 5000)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("25 megapixels")));
        assertThat(photosOfLamp()).isEmpty();
    }

    @Test
    void anUnknownProductIsNotFound() throws Exception {
        upload("/api/inventory/products/NONE/images", TestPictures.jpeg(10, 10)).andExpect(status().isNotFound());
        send(put("/api/inventory/products/NONE/images/order"), "{\"imageIds\": []}").andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/inventory/products/NONE/images/a").header("Authorization", admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void aNewOrderNamesExactlyTheCurrentPhotos() throws Exception {
        String a = add();
        String b = add();

        reorder("\"" + a + "\"").andExpect(status().isConflict());
        reorder("\"" + a + "\",\"" + b + "\",\"x\"").andExpect(status().isConflict());

        assertThat(photosOfLamp()).containsExactly(a, b);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"imageIds\": null}", "{\"imageIds\": [null]}", "{\"imageIds\": [", "" })
    void anUnreadableOrderIsABadRequest(String body) throws Exception {
        send(put(LAMP + "/order"), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void anUploadIsAFormWithAFile() throws Exception {
        send(post(LAMP), "{}").andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
        mockMvc.perform(multipart(LAMP).file(new MockMultipartFile("photo", new byte[] { 1 }))
                .header("Authorization", admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("file")));
    }

    /** An admin who has the product form open can still save it after photos were changed. */
    @Test
    void photosDoNotChangeTheVersionOfTheProduct() throws Exception {
        String a = add();
        String b = add();
        reorder("\"" + b + "\",\"" + a + "\"").andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT version FROM products WHERE external_id = 'LAMP'", Long.class))
                .isZero();
    }

    @ParameterizedTest
    @CsvSource({ "customer, 403", "warehouse, 403", ", 401" })
    void onlyAdminsChangePhotos(String username, int expected) throws Exception {
        String photo = add();
        String token = username == null ? null : bearer(username);

        assertThat(statusAs(token, multipart(LAMP).file(file(TestPictures.jpeg(10, 10))))).isEqualTo(expected);
        assertThat(statusAs(token, put(LAMP + "/order").contentType(MediaType.APPLICATION_JSON)
                .content("{\"imageIds\": [\"" + photo + "\"]}"))).isEqualTo(expected);
        assertThat(statusAs(token, delete(LAMP + "/" + photo))).isEqualTo(expected);
        assertThat(photosOfLamp()).containsExactly(photo);
    }

    @RepeatedTest(5)
    void twoUploadsAtOnceCannotExceedTheLimit() throws Exception {
        images.save(new ProductImages("LAMP", List.of("1", "2", "3", "4")));
        byte[] picture = TestPictures.jpeg(300, 300);
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> running = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                running.add(threads.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return upload(LAMP, picture).andReturn().getResponse().getStatus();
                }));
            }
            assertThat(List.of(running.get(0).get(30, TimeUnit.SECONDS), running.get(1).get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            threads.shutdownNow();
        }
        assertThat(photosOfLamp()).hasSize(5);
    }

    /** Pictures are processed one at a time. Uploads that wait must not take the connections that orders need. */
    @Test
    void anUploadHoldsNoDatabaseConnectionWhileItsPictureIsProcessed() throws Exception {
        AtomicInteger connections = new AtomicInteger(-1);
        MockMultipartFile photo = new MockMultipartFile("file", TestPictures.jpeg(10, 10)) {
            @Override
            public InputStream getInputStream() throws IOException {
                connections.set(pool.getHikariPoolMXBean().getActiveConnections());
                return super.getInputStream();
            }
        };

        mockMvc.perform(multipart(LAMP).file(photo).header("Authorization", admin)).andExpect(status().isCreated());

        assertThat(connections).hasValue(0);
    }

    private int statusAs(String token, MockHttpServletRequestBuilder request) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private String add() throws Exception {
        return json(upload(LAMP, TestPictures.jpeg(40, 30)).andExpect(status().isCreated())).get("id").asText();
    }

    private ResultActions upload(String address, byte[] content) throws Exception {
        return mockMvc.perform(multipart(address).file(file(content)).header("Authorization", admin));
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "photo.jpg", "image/jpeg", content);
    }

    private ResultActions reorder(String quotedIds) throws Exception {
        return send(put(LAMP + "/order"), "{\"imageIds\": [" + quotedIds + "]}");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request.header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private List<String> photosOfLamp() {
        return images.findByProductId("LAMP").getImageIds();
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String bearer(String username) throws Exception {
        return "Bearer " + TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
    }
}
