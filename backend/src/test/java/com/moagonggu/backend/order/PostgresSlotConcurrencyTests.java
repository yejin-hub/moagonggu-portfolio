package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.*;

import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Runs only against a database created and owned by this Testcontainers instance. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PostgresSlotConcurrencyTests {
    private PostgreSQLContainer postgres;
    private ConfigurableApplicationContext context;
    private String url;
    private String username;
    private String password;

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = com.moagonggu.backend.domain.GroupBuyOrder.class)
    @EnableJpaRepositories(basePackageClasses = com.moagonggu.backend.repository.GroupBuyOrderRepository.class)
    @Import({OrderService.class, com.moagonggu.backend.groupbuy.CurrentUserResolver.class,
        com.moagonggu.backend.groupbuy.RecruitmentState.class})
    static class DatabaseConfig {
        @Bean com.moagonggu.backend.notification.MemberNotificationService notifications() {
            return org.mockito.Mockito.mock(com.moagonggu.backend.notification.MemberNotificationService.class);
        }
    }

    record Fixture(UUID group, UUID leader, UUID product, List<UUID> participants) {}

    @BeforeAll
    void startContainerAndMigrate() throws Exception {
        postgres = new PostgreSQLContainer("postgres:16-alpine");
        postgres.start();
        url = postgres.getJdbcUrl();
        username = postgres.getUsername();
        password = postgres.getPassword();

        // A fresh container must have no application schema. Never accept a preexisting DB.
        assertEquals(0, scalar("select count(*) from information_schema.tables where table_schema='public'"));
        Flyway flyway = Flyway.configure().dataSource(url, username, password)
            .locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).load();
        var result = flyway.migrate();
        assertEquals(22, result.migrationsExecuted);
        flyway.validate();
        var applied = flyway.info().applied();
        assertEquals(22, applied.length);
        for (int version = 1; version <= 22; version++) {
            assertEquals(Integer.toString(version), applied[version - 1].getVersion().getVersion());
        }
        assertEquals(1, scalar("select count(*) from information_schema.columns where table_name='products' and column_name='slot_code'"));
        assertEquals(1, scalar("select count(*) from information_schema.columns where table_name='products' and column_name='reserved_quantity'"));

        context = new SpringApplicationBuilder(DatabaseConfig.class).web(WebApplicationType.NONE).run(
            "--spring.config.name=postgres-container-only",
            "--spring.datasource.url=" + url,
            "--spring.datasource.username=" + username,
            "--spring.datasource.password=" + password,
            "--spring.jpa.hibernate.ddl-auto=validate",
            "--spring.flyway.enabled=false",
            "--spring.main.banner-mode=off",
            "--logging.level.root=WARN");
    }

    @AfterAll
    void stopContainer() {
        if (context != null) context.close();
        if (postgres != null) postgres.stop();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, username, password);
    }

    private int execute(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            return statement.executeUpdate();
        }
    }

    private long scalar(String sql, Object... values) throws SQLException {
        try (var connection = connect(); var statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getLong(1);
            }
        }
    }

    private Fixture fixture(int participantCount) throws SQLException {
        UUID group = UUID.randomUUID(), leader = UUID.randomUUID(), product = UUID.randomUUID();
        List<UUID> participants = new ArrayList<>();
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            execute(connection, "insert into users(id,display_name,status,nickname_configured) values (?,'Test leader','ACTIVE',true)", leader);
            for (int i = 0; i < participantCount; i++) {
                UUID id = UUID.randomUUID();
                participants.add(id);
                execute(connection, "insert into users(id,display_name,status,nickname_configured) values (?,'Test participant','ACTIVE',true)", id);
            }
            execute(connection, "insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type,bank_name,bank_account,bank_holder,payment_hours) values (?,'Slot test',?,'RECRUITING',now()-interval '1 hour',now()+interval '1 hour','SLOT','Test bank','0000000000','Test holder',24)", group, leader);
            execute(connection, "insert into products(id,group_buy_id,name,unit_price,stock_quantity,reserved_quantity,slot_code) values (?,?,'Test slot',10,1,0,'SLOT-A')", product, group);
            connection.commit();
        }
        return new Fixture(group, leader, product, participants);
    }

    private EmailAuthenticationToken auth(UUID id) {
        return new EmailAuthenticationToken(new MemberPrincipal(id, "Test participant"));
    }

    private OrderDtos.CreateRequest request(Fixture fixture) {
        return new OrderDtos.CreateRequest(List.of(new OrderDtos.ItemRequest(fixture.product(), 1)),
            "TEST RECIPIENT", "00000000000", "00000", "TEST ADDRESS", null, UUID.randomUUID());
    }

    private OrderService orders() { return context.getBean(OrderService.class); }

    private <T> List<T> concurrently(List<Callable<T>> tasks) throws Exception {
        var pool = Executors.newFixedThreadPool(tasks.size());
        var ready = new CountDownLatch(tasks.size());
        var start = new CountDownLatch(1);
        try {
            var futures = tasks.stream().map(task -> pool.submit(() -> {
                ready.countDown();
                if (!start.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Start barrier timed out");
                return task.call();
            })).toList();
            assertTrue(ready.await(15, TimeUnit.SECONDS), "Workers failed to reach start barrier");
            start.countDown();
            List<T> results = new ArrayList<>();
            for (var future : futures) results.add(future.get(30, TimeUnit.SECONDS));
            return results;
        } finally {
            start.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void tenParticipantsContendForOneSlot() throws Exception {
        Fixture fixture = fixture(10);
        List<Callable<Boolean>> tasks = fixture.participants().stream().<Callable<Boolean>>map(participant -> () -> {
            try {
                orders().create(fixture.group(), request(fixture), auth(participant));
                return true;
            } catch (ResponseStatusException conflict) {
                assertEquals(409, conflict.getStatusCode().value());
                return false;
            }
        }).toList();
        assertEquals(1, concurrently(tasks).stream().filter(Boolean::booleanValue).count());
        assertEquals(1, scalar("select reserved_quantity from products where id=?", fixture.product()));
        assertEquals(1, scalar("select count(*) from orders where group_buy_id=? and status='PENDING'", fixture.group()));
    }

    @Test
    void duplicateRequestsFromOneParticipantCreateOneActiveOrder() throws Exception {
        Fixture fixture = fixture(1);
        UUID participant = fixture.participants().get(0);
        List<Callable<Boolean>> tasks = List.of(
            () -> attemptCreate(fixture, participant),
            () -> attemptCreate(fixture, participant));
        assertEquals(1, concurrently(tasks).stream().filter(Boolean::booleanValue).count());
        assertEquals(1, scalar("select count(*) from orders where group_buy_id=? and participant_id=? and status<>'CANCELLED'", fixture.group(), participant));
        assertEquals(1, scalar("select reserved_quantity from products where id=?", fixture.product()));
    }

    private boolean attemptCreate(Fixture fixture, UUID participant) {
        try {
            orders().create(fixture.group(), request(fixture), auth(participant));
            return true;
        } catch (ResponseStatusException conflict) {
            assertEquals(409, conflict.getStatusCode().value());
            return false;
        }
    }

    @Test
    void expiryAndNewRequestCannotDoubleReserveSlot() throws Exception {
        Fixture fixture = fixture(2);
        UUID original = orders().create(fixture.group(), request(fixture), auth(fixture.participants().get(0))).id();
        try (var connection = connect()) {
            execute(connection, "update orders set payment_deadline=now()-interval '1 second' where id=?", original);
        }
        List<String> results = concurrently(List.of(
            () -> { orders().expire(original); return "expired"; },
            () -> {
                try {
                    return orders().create(fixture.group(), request(fixture), auth(fixture.participants().get(1))).status().name();
                } catch (ResponseStatusException conflict) {
                    assertEquals(409, conflict.getStatusCode().value());
                    return "conflict";
                }
            }));
        assertEquals("expired", results.get(0));
        assertEquals(1, scalar("select reserved_quantity from products where id=?", fixture.product()));
        assertEquals(1, scalar("select count(*) from orders where group_buy_id=? and status='PENDING'", fixture.group()));
        assertEquals(1, scalar("select count(*) from orders where id=? and status='CANCELLED'", original));
    }

    @Test
    void paymentConfirmationAndExpirySerializeOnOrder() throws Exception {
        Fixture fixture = fixture(1);
        UUID order = orders().create(fixture.group(), request(fixture), auth(fixture.participants().get(0))).id();
        try (var connection = connect()) {
            execute(connection, "update orders set payment_deadline=now()-interval '1 second' where id=?", order);
        }
        List<String> results = concurrently(List.of(
            () -> { orders().expire(order); return "expired"; },
            () -> {
                try {
                    return orders().confirm(order, auth(fixture.leader())).status().name();
                } catch (ResponseStatusException conflict) {
                    assertEquals(409, conflict.getStatusCode().value());
                    return "conflict";
                }
            }));
        assertEquals(List.of("expired", "conflict"), results);
        assertEquals(1, scalar("select count(*) from orders where id=? and status='CANCELLED'", order));
        assertEquals(0, scalar("select reserved_quantity from products where id=?", fixture.product()));

        Fixture unexpired = fixture(1);
        UUID paidOrder = orders().create(unexpired.group(), request(unexpired), auth(unexpired.participants().get(0))).id();
        List<String> paidResults = concurrently(List.of(
            () -> { orders().expire(paidOrder); return "checked"; },
            () -> orders().confirm(paidOrder, auth(unexpired.leader())).status().name()));
        assertEquals(List.of("checked", "CONFIRMED"), paidResults);
        assertEquals(1, scalar("select count(*) from orders where id=? and status='CONFIRMED'", paidOrder));
        assertEquals(1, scalar("select reserved_quantity from products where id=?", unexpired.product()));
    }

    @Test
    void failedTransactionRollsBackReservation() throws Exception {
        Fixture fixture = fixture(1);
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            execute(connection, "update products set reserved_quantity=reserved_quantity+1 where id=?", fixture.product());
            SQLException failure = assertThrows(SQLException.class,
                () -> execute(connection, "update products set reserved_quantity=reserved_quantity+1 where id=?", fixture.product()));
            assertEquals("23514", failure.getSQLState());
            connection.rollback();
        }
        assertEquals(0, scalar("select reserved_quantity from products where id=?", fixture.product()));
        assertEquals(0, scalar("select count(*) from orders where group_buy_id=?", fixture.group()));
    }
}
