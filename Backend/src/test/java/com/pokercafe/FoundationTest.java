package com.pokercafe;

import java.sql.*;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class FoundationTest {
    private static final String SCHEMA = "test_" + UUID.randomUUID().toString().replace("-", "");
    private static PostgreSQLContainer container;
    private static String url, user, password;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        registry.add("jwt.secret", () -> java.util.Base64.getEncoder().encodeToString(key));
        url = System.getenv("TEST_DB_URL");
        if (url == null) {
            container = new PostgreSQLContainer("postgres:17-alpine");
            container.start();
            url = container.getJdbcUrl();
            user = container.getUsername();
            password = container.getPassword();
        } else {
            user = System.getenv("TEST_DB_USER");
            password = System.getenv("TEST_DB_PASSWORD");
        }
        registry.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> password);
        registry.add("spring.flyway.default-schema", () -> SCHEMA);
    }

    @AfterAll
    static void releaseDatabase() throws SQLException {
        if (container != null) {
            container.stop();
        } else if (url != null) {
            try (Connection connection = DriverManager.getConnection(url, user, password);
                 Statement stmt = connection.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
            }
        }
    }

    @Autowired MockMvc mvc;
    @Autowired Flyway flyway;
    @Autowired DataSource dataSource;

    @Test
    void postgresAndMigrationsAreReady() throws SQLException {
        flyway.validate();
        var versions = java.util.Arrays.stream(flyway.info().applied())
                .filter(migration -> migration.getVersion() != null)
                .map(migration -> migration.getVersion().toString()).toList();
        assertEquals(java.util.List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"), versions);
        try (Connection db = dataSource.getConnection(); Statement stmt = db.createStatement();
             ResultSet roles = stmt.executeQuery("SELECT count(*) FROM roles")) {
            assertTrue(roles.next());
            assertEquals(3, roles.getInt(1));
        }
        try (Connection db = dataSource.getConnection(); Statement stmt = db.createStatement();
             ResultSet tables = stmt.executeQuery("SELECT count(*) FROM information_schema.tables WHERE table_schema=current_schema() AND table_type='BASE TABLE' AND table_name <> 'flyway_schema_history'")) {
            assertTrue(tables.next());
            assertEquals(27, tables.getInt(1));
        }
        try (Connection db = dataSource.getConnection(); Statement stmt = db.createStatement();
             ResultSet idx = stmt.executeQuery("""
                     SELECT count(*) FROM pg_indexes WHERE schemaname=current_schema()
                     AND indexname IN ('ix_payments_confirmed_effective_at','ix_orders_paid_status_time','ix_inventory_tx_created_op','ix_shifts_opened_at_business')
                     """)) {
            assertTrue(idx.next());
            assertEquals(4, idx.getInt(1));
        }
    }

    @Test
    void upgradesFromV6ToV9PreservingExistingData() throws SQLException {
        String upgradeSchema = "upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection db = dataSource.getConnection(); Statement stmt = db.createStatement()) {
            stmt.execute("CREATE SCHEMA " + upgradeSchema);
            try {
                Flyway v6 = Flyway.configure().dataSource(dataSource).schemas(upgradeSchema).target("6").load();
                v6.migrate();
                stmt.execute("SET search_path TO " + upgradeSchema);
                stmt.execute("INSERT INTO poker_tables(label) VALUES ('Table-Up')");
                stmt.execute("INSERT INTO products(code,name,category,price) VALUES ('SKU-1','Tea','TEA',10000)");
                Flyway v8 = Flyway.configure().dataSource(dataSource).schemas(upgradeSchema).target("8").load();
                v8.migrate();
                try (ResultSet rs = stmt.executeQuery("SELECT capacity, active FROM poker_tables WHERE label='Table-Up'")) {
                    assertTrue(rs.next());
                    assertEquals(9, rs.getInt("capacity"));
                    assertTrue(rs.getBoolean("active"));
                }
                assertThrows(SQLException.class, () -> stmt.execute("INSERT INTO products(code,name,category,price) VALUES ('sku-1','Dup','TEA',10000)"));

                // Upgrade V8 -> V9 -> V10 with existing sample data preserved
                stmt.execute("INSERT INTO users(username,password_hash,full_name,email,phone,role_code) VALUES ('u-up','hash','User Up','up@example.invalid','0','PLAYER')");
                stmt.execute("INSERT INTO player_profiles(user_id) SELECT id FROM users WHERE username='u-up'");
                stmt.execute("INSERT INTO table_assignments(table_id,seat_number,player_id) SELECT t.id,1,p.user_id FROM poker_tables t,player_profiles p WHERE t.label='Table-Up'");
                Flyway v9 = Flyway.configure().dataSource(dataSource).schemas(upgradeSchema).target("9").load();
                v9.migrate();
                stmt.execute("INSERT INTO tournament_templates(code,name,configuration) VALUES ('TPL-UP','Upgrade Tour','{\"name\":\"Upgrade Tour\"}')");
                stmt.execute("INSERT INTO tournament_sessions(template_id,created_by,template_snapshot,status) SELECT t.id,u.id,t.configuration,'CREATED' FROM tournament_templates t, users u WHERE u.username='u-up'");
                Flyway latest = Flyway.configure().dataSource(dataSource).schemas(upgradeSchema).load();
                latest.migrate();
                try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM shift_templates WHERE code IN ('MORNING','AFTERNOON','NIGHT')")) {
                    assertTrue(rs.next());
                    assertEquals(3, rs.getInt(1));
                }
                try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM table_assignments")) {
                    assertTrue(rs.next());
                    assertEquals(1, rs.getInt(1));
                }
                try (ResultSet rs = stmt.executeQuery("SELECT code, name FROM tournament_sessions")) {
                    assertTrue(rs.next());
                    assertTrue(rs.getString("code").startsWith("TOUR-"));
                    assertEquals("Upgrade Tour", rs.getString("name"));
                }
            } finally {
                stmt.execute("SET search_path TO " + SCHEMA);
                stmt.execute("DROP SCHEMA IF EXISTS " + upgradeSchema + " CASCADE");
            }
        }
    }

    @Test
    void exposesHealthAndDevelopmentDocumentation() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.openapi").exists());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void deniesUnimplementedApisAndCorrelatesErrors() throws Exception {
        String id = UUID.randomUUID().toString();
        mvc.perform(post("/api/v1/orders").header("X-Request-ID", id))
                .andExpect(status().isUnauthorized()).andExpect(header().string("X-Request-ID", id))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED")).andExpect(jsonPath("$.requestId").value(id));
        mvc.perform(post("/api/v1/tournaments").header("X-Request-ID", id))
                .andExpect(status().isUnauthorized()).andExpect(header().string("X-Request-ID", id))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED")).andExpect(jsonPath("$.requestId").value(id));
        mvc.perform(get("/api/v1/reports/revenue").header("X-Request-ID", id))
                .andExpect(status().isUnauthorized()).andExpect(header().string("X-Request-ID", id))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED")).andExpect(jsonPath("$.requestId").value(id));
        mvc.perform(get("/api/v1/analytics/future").header("X-Request-ID", id))
                .andExpect(status().isForbidden()).andExpect(header().string("X-Request-ID", id))
                .andExpect(jsonPath("$.code").value("FORBIDDEN")).andExpect(jsonPath("$.requestId").value(id));
        mvc.perform(get("/actuator/env")).andExpect(status().isForbidden());
    }

    @Test
    void databaseRejectsDuplicateFinancialOperations() throws SQLException {
        try (Connection db = dataSource.getConnection(); Statement s = db.createStatement()) {
            db.setAutoCommit(false);
            try {
                s.execute("INSERT INTO users(username,password_hash,full_name,email,phone,role_code) VALUES ('fixture','fixture-hash','Fixture','fixture@example.invalid','0','PLAYER')");
                s.execute("INSERT INTO player_profiles(user_id) SELECT id FROM users");
                s.execute("INSERT INTO poker_tables(label) VALUES ('A')");
                String seat = "INSERT INTO table_assignments(table_id,seat_number,player_id) SELECT t.id,1,p.user_id FROM poker_tables t,player_profiles p";
                s.execute(seat);
                reject(db,s,seat,"23505");
                s.execute("INSERT INTO shift_templates(name,starts_at,ends_at) VALUES ('Fixture','08:00','16:00')");
                String shift = "INSERT INTO shifts(code,template_id,cashier_id,business_date,opened_at,opening_cash) SELECT gen_random_uuid()::text,t.id,u.id,current_date,now(),0 FROM shift_templates t,users u WHERE t.name='Fixture'";
                s.execute(shift);
                reject(db, s, shift, "23505");
                reject(db,s,"INSERT INTO products(code,name,category,price,stock) VALUES ('X','X','TEA',1,-1)", "23514");
                s.execute("INSERT INTO products(code,name,category,price,stock) VALUES ('OK','OK','TEA',100,10)");
                s.execute("INSERT INTO orders(number,checkout_key,cashier_id,subtotal,status) SELECT 'F',gen_random_uuid(),id,0,'COMPLETED' FROM users");
                reject(db, s, "UPDATE orders SET subtotal=100 WHERE number='F'", "23514");
                reject(db, s, "DELETE FROM orders WHERE number='F'", "23514");
                reject(db, s, "INSERT INTO order_items(order_id,product_id,product_name,unit_price,quantity) SELECT o.id,p.id,'OK',100,1 FROM orders o,products p WHERE o.number='F' AND p.code='OK'", "23514");
                String payment = "INSERT INTO payments(order_id,method,amount_received) SELECT id,'CASH',0 FROM orders";
                s.execute(payment);
                reject(db,s,payment,"23505");
                reject(db, s, "UPDATE payments SET amount_received=99", "23514");
                reject(db, s, "DELETE FROM payments", "23514");
                s.execute("INSERT INTO tournament_templates(code,name,configuration) VALUES ('T','T','{}')");
                s.execute("INSERT INTO tournament_sessions(template_id,created_by,template_snapshot,status) SELECT t.id,u.id,'{}','FINISHED' FROM tournament_templates t, users u");
                reject(db, s, "UPDATE tournament_sessions SET entries = 9 WHERE status = 'FINISHED'", "23514");
                reject(db, s, "DELETE FROM tournament_sessions WHERE status = 'FINISHED'", "23514");
                String reward = "INSERT INTO point_requests(code,session_id,requester_id,kind,reason) SELECT gen_random_uuid()::text,t.id,u.id,'TOUR_REWARD','fixture' FROM tournament_sessions t,users u";
                s.execute(reward);
                reject(db,s,reward,"23505");
                s.execute("INSERT INTO point_request_items(request_id,player_id,amount,top_rank) SELECT r.id,p.user_id,1,1 FROM point_requests r,player_profiles p");
                s.execute("UPDATE point_requests SET status='APPROVED', reviewer_id=requester_id, reviewed_at=now()");
                reject(db,s,"UPDATE point_requests SET status='PENDING', reviewed_at=NULL, reviewer_id=NULL","23514");
                reject(db,s,"UPDATE point_request_items SET amount = 999","23514");
                String credit = "INSERT INTO point_transactions(request_item_id,balance_after) SELECT id,1 FROM point_request_items";
                s.execute(credit);
                reject(db,s,credit,"23505");
                reject(db,s,"UPDATE point_transactions SET balance_after = 999","23514");
                reject(db,s,"DELETE FROM point_transactions","23514");
                reject(db,s,reward,"23505");
            } finally {
                db.rollback();
            }
        }
    }

    private static void reject(Connection db, Statement s, String sql, String state) throws SQLException {
        Savepoint point = db.setSavepoint();
        assertEquals(state, assertThrows(SQLException.class, () -> s.execute(sql)).getSQLState());
        db.rollback(point);
    }
}
