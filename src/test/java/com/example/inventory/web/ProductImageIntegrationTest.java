package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.application.ports.PhotoProcessor.Photo;
import com.example.inventory.application.ports.ProductImageFiles;
import com.example.inventory.domain.entities.ProductImages;
import com.example.inventory.domain.repositories.ProductImageRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManagerFactory;

/** What customers see of photos. Six products, of which LAMP has the photos a and b, in this order. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(scripts = "/catalog-test-data.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class ProductImageIntegrationTest {

    private static final String DETAILS = """
            {"name": "Lamp", "description": "New", "price": "45.00", "currency": "USD", "quantityInStock": 5,
             "category": "lighting"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductImageRepository images;

    @Autowired
    private ProductImageFiles files;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void addPhotos() {
        images.save(new ProductImages("LAMP", List.of("a", "b")));
        files.store("a", new Photo(new byte[] { 1 }, new byte[] { 2 }));
        files.store("b", new Photo(new byte[] { 3 }, new byte[] { 4 }));
    }

    @Test
    void aProductListsItsPhotosInOrder() throws Exception {
        mockMvc.perform(get("/api/products/LAMP").header("Authorization", bearer("customer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].id").value("a"))
                .andExpect(jsonPath("$.images[0].smallUrl").value("/images/a/small"))
                .andExpect(jsonPath("$.images[0].largeUrl").value("/images/a/large"))
                .andExpect(jsonPath("$.images[1].id").value("b"));
        mockMvc.perform(get("/api/products/BULB").header("Authorization", bearer("customer")))
                .andExpect(jsonPath("$.images").isArray())
                .andExpect(jsonPath("$.images").isEmpty());
    }

    @Test
    void theProductListShowsPhotosToo() throws Exception {
        mockMvc.perform(get("/api/products?category=lighting").header("Authorization", bearer("customer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("BULB"))
                .andExpect(jsonPath("$.content[0].images").isEmpty())
                .andExpect(jsonPath("$.content[1].images.length()").value(2));
    }

    @Test
    void creatingAndUpdatingAProductAnswersWithItsPhotos() throws Exception {
        mockMvc.perform(put("/api/inventory/products/LAMP").header("Authorization", bearer("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(DETAILS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images[1].id").value("b"));
        mockMvc.perform(post("/api/inventory/products").header("Authorization", bearer("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(DETAILS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.images").isArray())
                .andExpect(jsonPath("$.images").isEmpty());
    }

    @Test
    void aLongerPageNeedsNoMoreQueries() throws Exception {
        String token = bearer("customer");
        long two = countQueries(token, 2);
        assertThat(countQueries(token, 6)).isEqualTo(two);

        for (String product : List.of("BULB", "CHAIR", "SOLD-OUT")) {
            images.save(new ProductImages(product, List.of(product + "-1", product + "-2")));
        }

        assertThat(countQueries(token, 2)).isEqualTo(two);
        assertThat(countQueries(token, 6)).isEqualTo(two);
    }

    @Test
    void everyoneCanOpenAPhotoAndKeepIt() throws Exception {
        mockMvc.perform(get("/api/images/a/small"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(new byte[] { 1 }))
                .andExpect(header().stringValues("Cache-Control", "max-age=31536000, public, immutable"))
                .andExpect(header().doesNotExist("Pragma"));
        mockMvc.perform(get("/api/images/b/large").accept(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(new byte[] { 4 }));
    }

    /** Apps send their access token along with everything, and it has often expired by now. */
    @Test
    void anExpiredLoginDoesNotBlockAPhoto() throws Exception {
        mockMvc.perform(get("/api/images/a/small").header("Authorization", "Bearer expired"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/images/unknown/small", "/api/images/a/medium", "/api/images/a/SMALL" })
    void anUnknownPhotoIsNotFoundAndNotKept(String address) throws Exception {
        mockMvc.perform(get(address).accept(MediaType.IMAGE_JPEG))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value(address))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void aPhotoCannotBeSentToItsAddress() throws Exception {
        mockMvc.perform(post("/api/images/a/small"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "GET"))
                .andExpect(jsonPath("$.status").value(405));
    }

    private long countQueries(String token, int size) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(get("/api/products?size=" + size).header("Authorization", token))
                    .andExpect(jsonPath("$.content.length()").value(size));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private String bearer(String username) throws Exception {
        return "Bearer " + TestAuthHelper.obtainAccessToken(mockMvc, objectMapper, username, username);
    }
}
