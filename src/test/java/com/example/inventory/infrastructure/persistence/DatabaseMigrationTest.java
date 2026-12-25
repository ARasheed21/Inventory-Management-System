package com.example.inventory.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ActiveProfiles;

/** Upgrades a database that Hibernate made before Flyway, in a schema of its own. */
@SpringBootTest
@ActiveProfiles("test")
class DatabaseMigrationTest {

    private static final String SCHEMA = "UPGRADE_TEST";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway applicationFlyway;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void createAnOldDatabase() throws SQLException {
        dropSchema();
        jdbc.execute("CREATE SCHEMA \"" + SCHEMA + "\"");
        try (Connection connection = dataSource.getConnection()) {
            String usualSchema = connection.getSchema();
            connection.setSchema(SCHEMA);
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema-made-by-hibernate.sql"));
            connection.setSchema(usualSchema);
        }
        jdbc.update("INSERT INTO " + table("products")
                + " (external_id, name, price, currency, quantity_in_stock, version)"
                + " VALUES ('LAMP', 'Lamp', 10.00, 'USD', 10, 0), ('DESK', 'Desk', 200.00, 'USD', 5, 0)");
        order("waiting", "PENDING", 3);
        order("paid", "PAID", 2);
    }

    @AfterEach
    void dropSchema() {
        jdbc.execute("DROP SCHEMA IF EXISTS \"" + SCHEMA + "\" CASCADE");
    }

    @Test
    void countsTheUnitsOfPendingOrders() {
        settings().load().migrate();

        assertEquals(3, reserved("LAMP"));
        assertEquals(0, reserved("DESK"));
    }

    @Test
    void ordersFromBeforeGetAnUnknownAddressAndProductName() {
        settings().load().migrate();

        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM " + table("orders") + " o JOIN "
                + table("order_items") + " i ON i.order_id = o.id WHERE o.shipping_street = 'Unknown'"
                + " AND o.shipping_city = 'Unknown' AND o.shipping_country = 'ZZ' AND i.product_name = 'Unknown'",
                Integer.class));
    }

    @Test
    void correctsACountThatWasNeverFilled() {
        jdbc.execute("ALTER TABLE " + table("products") + " ADD COLUMN quantity_reserved INTEGER DEFAULT 0 NOT NULL");
        jdbc.execute("ALTER TABLE " + table("products_aud") + " ADD COLUMN quantity_reserved INTEGER");

        settings().load().migrate();

        assertEquals(3, reserved("LAMP"));
    }

    @Test
    void theUpgradedDatabaseFitsTheEntities() {
        assertThatThrownBy(this::validateWithHibernate).hasStackTraceContaining("Schema-validation: missing");

        settings().load().migrate();

        validateWithHibernate();
    }

    private void validateWithHibernate() {
        LocalContainerEntityManagerFactoryBean hibernate = new LocalContainerEntityManagerFactoryBean();
        hibernate.setDataSource(dataSource);
        hibernate.setPackagesToScan("com.example.inventory");
        hibernate.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        hibernate.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "validate",
                "hibernate.default_schema", "`" + SCHEMA + "`"));
        try {
            hibernate.afterPropertiesSet();
        } finally {
            hibernate.destroy();
        }
    }

    private FluentConfiguration settings() {
        return Flyway.configure().configuration(applicationFlyway.getConfiguration())
                .dataSource(dataSource).schemas(SCHEMA).defaultSchema(SCHEMA);
    }

    private void order(String id, String status, int quantity) {
        jdbc.update("INSERT INTO " + table("orders") + " (external_id, customer_id, status, total_amount, currency,"
                + " created_at, updated_at, reserved_until, version) VALUES (?, 'customer', ?, 30.00, 'USD',"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)", id, status);
        jdbc.update("INSERT INTO " + table("order_items") + " (order_id, product_id, quantity, unit_price, sku)"
                + " SELECT id, 'LAMP', ?, 10.00, 'LAMP' FROM " + table("orders") + " WHERE external_id = ?",
                quantity, id);
    }

    private int reserved(String productId) {
        return jdbc.queryForObject("SELECT quantity_reserved FROM " + table("products") + " WHERE external_id = ?",
                Integer.class, productId);
    }

    private static String table(String name) {
        return "\"" + SCHEMA + "\"." + name;
    }
}
