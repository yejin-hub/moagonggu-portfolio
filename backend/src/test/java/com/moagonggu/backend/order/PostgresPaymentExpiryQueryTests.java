package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Queries only a PostgreSQL database owned by this test's disposable container. */
class PostgresPaymentExpiryQueryTests {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = GroupBuyOrder.class)
    @EnableJpaRepositories(basePackageClasses = GroupBuyOrderRepository.class)
    static class DatabaseConfig {}

    @Test
    void scansExpiredOrdersInIdOrderAcrossPagesAndExcludesOtherOrders() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            String url = postgres.getJdbcUrl(), user = postgres.getUsername(), password = postgres.getPassword();
            Flyway.configure().dataSource(url, user, password).locations("classpath:db/migration")
                .baselineOnMigrate(false).cleanDisabled(true).load().migrate();

            Instant now = Instant.parse("2026-01-01T00:00:00Z");
            UUID group = UUID.randomUUID(), leader = UUID.randomUUID();
            List<UUID> participants = new ArrayList<>();
            try (var connection = DriverManager.getConnection(url, user, password);
                 var sql = connection.createStatement()) {
                sql.executeUpdate("insert into users(id,display_name,status) values ('" + leader + "','Leader','ACTIVE')");
                sql.executeUpdate("""
                    insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type)
                    values ('%s','Expiry fixture','%s','RECRUITING',now()-interval '1 day',now()+interval '1 day','ORDER')
                    """.formatted(group, leader));
                for (int number = 1; number <= 207; number++) {
                    UUID participant = UUID.randomUUID();
                    participants.add(participant);
                    sql.addBatch("insert into users(id,display_name,status) values ('" + participant
                        + "','Buyer','ACTIVE')");
                }
                sql.executeBatch();
                sql.clearBatch();
                for (int number = 1; number <= 207; number++) {
                    String status = number == 207 ? "CANCELLED" : "PENDING";
                    Instant deadline = number == 206 ? now.plusSeconds(1)
                        : number == 205 ? now : now.minusSeconds(1);
                    sql.addBatch("""
                        insert into orders(id,group_buy_id,participant_id,status,total_amount,created_at,payment_deadline)
                        values ('%s','%s','%s','%s',100,'%s','%s')
                        """.formatted(id(number), group, participants.get(number - 1), status, now, deadline));
                }
                sql.executeBatch();
            }

            try (var context = new SpringApplicationBuilder(DatabaseConfig.class).web(WebApplicationType.NONE).run(
                    "--spring.config.name=postgres-container-only",
                    "--spring.datasource.url=" + url,
                    "--spring.datasource.username=" + user,
                    "--spring.datasource.password=" + password,
                    "--spring.jpa.hibernate.ddl-auto=validate",
                    "--spring.flyway.enabled=false",
                    "--spring.main.banner-mode=off",
                    "--logging.level.root=WARN")) {
                var orders = context.getBean(GroupBuyOrderRepository.class);
                var batch = PageRequest.of(0, 100);
                List<UUID> expected = IntStream.rangeClosed(1, 205).mapToObj(PostgresPaymentExpiryQueryTests::id).toList();
                assertEquals(expected.subList(0, 100), orders.findExpiredIds(now, batch));
                assertEquals(expected.subList(100, 200), orders.findExpiredIdsAfter(id(100), now, batch));
                assertEquals(expected.subList(200, 205), orders.findExpiredIdsAfter(id(200), now, batch));
                assertTrue(orders.findExpiredIdsAfter(id(205), now, batch).isEmpty());
                assertEquals(expected.subList(0, 100), orders.findExpiredIds(now, batch));
            }
        }
    }

    private static UUID id(int number) {
        return UUID.fromString("00000000-0000-0000-0000-" + String.format("%012x", number));
    }
}
