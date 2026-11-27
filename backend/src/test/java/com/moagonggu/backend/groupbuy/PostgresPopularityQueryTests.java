package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;

import com.moagonggu.backend.repository.GroupBuyFavoriteRepository;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import static org.mockito.Mockito.mock;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Real aggregation queries against a disposable PostgreSQL container only. */
class PostgresPopularityQueryTests {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = com.moagonggu.backend.domain.GroupBuyOrder.class)
    @EnableJpaRepositories(basePackageClasses = GroupBuyOrderRepository.class)
    @Import({GroupBuyService.class, CurrentUserResolver.class, RecruitmentState.class})
    static class DatabaseConfig {
        @Bean com.moagonggu.backend.storage.ImageService imageService() {
            return mock(com.moagonggu.backend.storage.ImageService.class);
        }
    }

    @Test void countsCurrentFavoritesAndSevenDayOrdersWithoutCancelledOrExpiredPending() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            String url = postgres.getJdbcUrl(), user = postgres.getUsername(), password = postgres.getPassword();
            Flyway flyway = Flyway.configure().dataSource(url, user, password)
                .locations("classpath:db/migration").baselineOnMigrate(false).cleanDisabled(true).load();
            flyway.migrate();
            assertTrue(java.util.Arrays.stream(flyway.info().applied())
                .anyMatch(migration -> "21".equals(migration.getVersion().getVersion())
                    && migration.getState() == org.flywaydb.core.api.MigrationState.SUCCESS));
            assertTrue(java.util.Arrays.stream(flyway.info().applied())
                .anyMatch(migration -> "22".equals(migration.getVersion().getVersion())
                    && migration.getState() == org.flywaydb.core.api.MigrationState.SUCCESS));
            Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
            Instant since = now.minus(Duration.ofDays(7));
            UUID leader = UUID.randomUUID(), group = UUID.randomUUID(), empty = UUID.randomUUID();
            UUID[] participants = new UUID[7];
            try (var connection = DriverManager.getConnection(url, user, password);
                 Statement sql = connection.createStatement()) {
                sql.executeUpdate("insert into users(id,display_name,status) values ('" + leader + "','Leader','ACTIVE')");
                for (int i = 0; i < participants.length; i++) {
                    participants[i] = UUID.randomUUID();
                    sql.executeUpdate("insert into users(id,display_name,status) values ('" + participants[i] + "','Buyer','ACTIVE')");
                }
                for (UUID id : List.of(group, empty)) sql.executeUpdate("""
                    insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type)
                    values ('%s','Fixture','%s','RECRUITING',now()-interval '1 day',now()+interval '1 day','ORDER')
                    """.formatted(id, leader));
                sql.executeUpdate("update group_buys set title='Fixture Popular',category_id='manga-one-piece' where id='" + group + "'");
                sql.executeUpdate("update group_buys set title='Fixture Zero',category_id='game-pokemon' where id='" + empty + "'");
                for (UUID id : List.of(group, empty)) sql.executeUpdate("""
                    insert into products(id,group_buy_id,name,unit_price,stock_quantity)
                    values ('%s','%s','Item',100,10)
                    """.formatted(UUID.randomUUID(), id));
                sql.executeUpdate("insert into group_buy_favorites(id,user_id,group_buy_id) values ('"
                    + UUID.randomUUID() + "','" + participants[0] + "','" + group + "')");
                insertOrder(sql, group, participants[0], "CONFIRMED", since, null);
                insertOrder(sql, group, participants[1], "COMPLETED", now, null);
                insertOrder(sql, group, participants[2], "PENDING", now, now.plusSeconds(60));
                insertOrder(sql, group, participants[3], "PENDING", now, null); // legacy without deadline
                insertOrder(sql, group, participants[4], "PENDING", now, now); // expired at boundary
                insertOrder(sql, group, participants[5], "CANCELLED", now, null);
                insertOrder(sql, group, participants[6], "CONFIRMED", since.minusNanos(1_000), null);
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
                var ids = List.of(group, empty);
                var favoriteCounts = context.getBean(GroupBuyFavoriteRepository.class).countByGroupIds(ids);
                var orderCounts = context.getBean(GroupBuyOrderRepository.class)
                    .countValidRecentByGroupIds(ids, since, now);
                assertEquals(1, favoriteCounts.size());
                assertEquals(group, favoriteCounts.get(0).getGroupId());
                assertEquals(1, favoriteCounts.get(0).getTotal());
                assertEquals(1, orderCounts.size());
                assertEquals(group, orderCounts.get(0).getGroupId());
                assertEquals(4, orderCounts.get(0).getTotal());
                var service = context.getBean(GroupBuyService.class);
                var first = service.list(0, 1, com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,
                    null, "Fixture", null, null, "popular");
                var second = service.list(1, 1, com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,
                    null, "Fixture", null, null, "popular");
                assertEquals(2, first.totalElements());
                assertEquals(List.of(group), first.content().stream().map(GroupBuyDtos.Summary::id).toList());
                assertEquals(List.of(empty), second.content().stream().map(GroupBuyDtos.Summary::id).toList());
                var filtered = service.list(0, 12, com.moagonggu.backend.domain.enums.GroupBuyStatus.RECRUITING,
                    null, "Fixture", "manga", null, "popular");
                assertEquals(List.of(group), filtered.content().stream().map(GroupBuyDtos.Summary::id).toList());
                assertEquals(0, service.list(0, 12, com.moagonggu.backend.domain.enums.GroupBuyStatus.CLOSED,
                    null, "Fixture", null, null, "popular").totalElements());
            }
        }
    }

    @Test void popularIdsApplyScoresTieBreaksPagingAndCatalogFilters() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            String url = postgres.getJdbcUrl(), user = postgres.getUsername(), password = postgres.getPassword();
            Flyway.configure().dataSource(url, user, password).locations("classpath:db/migration")
                .baselineOnMigrate(false).cleanDisabled(true).load().migrate();

            Instant now = Instant.parse("2025-01-20T00:00:00Z");
            Instant since = now.minus(Duration.ofDays(7));
            UUID leader = UUID.randomUUID();
            UUID[] buyers = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
            UUID orderScore = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID favoriteScore = UUID.fromString("00000000-0000-0000-0000-000000000002");
            UUID tieById = UUID.fromString("00000000-0000-0000-0000-000000000003");
            UUID tieByTime = UUID.fromString("00000000-0000-0000-0000-000000000004");
            UUID invalidOrders = UUID.fromString("00000000-0000-0000-0000-000000000005");
            try (var connection = DriverManager.getConnection(url, user, password);
                 Statement sql = connection.createStatement()) {
                sql.executeUpdate("insert into users(id,display_name,status) values ('" + leader + "','Leader','ACTIVE')");
                for (UUID buyer : buyers) sql.executeUpdate(
                    "insert into users(id,display_name,status) values ('" + buyer + "','Buyer','ACTIVE')");
                insertGroup(sql, orderScore, leader, "Alpha Order", "manga-one-piece", "ORDER", now.minusSeconds(3600), now);
                insertGroup(sql, favoriteScore, leader, "Beta Favorite", "game-pokemon", "ORDER", now.minusSeconds(600), now);
                insertGroup(sql, tieById, leader, "Alpha Tie", "manga-naruto", "ORDER", now.minusSeconds(3600), now);
                insertGroup(sql, tieByTime, leader, "Alpha Newer", "manga-one-piece", "SLOT", now.minusSeconds(1800), now);
                insertGroup(sql, invalidOrders, leader, "Alpha Invalid", "game-pokemon", "ORDER", now.minusSeconds(300), now);
                insertOrder(sql, orderScore, buyers[0], "CONFIRMED", since, null);
                insertOrder(sql, tieById, buyers[1], "CONFIRMED", now, null);
                insertFavorite(sql, favoriteScore, buyers[0]);
                for (int i = 0; i < 3; i++) insertFavorite(sql, tieByTime, buyers[i]);
                insertOrder(sql, invalidOrders, buyers[2], "CANCELLED", now, null);
                insertOrder(sql, invalidOrders, buyers[3], "PENDING", now, now.minusSeconds(1));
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
                var groups = context.getBean(GroupBuyRepository.class);
                var first = groups.findPopularIds(null, null, "%%", true, null, since, now, PageRequest.of(0, 2));
                var second = groups.findPopularIds(null, null, "%%", true, null, since, now, PageRequest.of(1, 2));
                var third = groups.findPopularIds(null, null, "%%", true, null, since, now, PageRequest.of(2, 2));
                assertEquals(List.of(tieByTime, tieById), first.getContent());
                assertEquals(List.of(orderScore, favoriteScore), second.getContent());
                assertEquals(List.of(invalidOrders), third.getContent());
                assertEquals(5, first.getTotalElements());
                assertEquals(3, first.getTotalPages());
                assertEquals(5, third.getTotalElements());
                assertEquals(List.of(tieByTime, tieById, orderScore, invalidOrders),
                    groups.findPopularIds(null, null, "%alpha%", false, null, since, now, PageRequest.of(0, 10)).getContent());
                assertEquals(List.of(tieByTime, tieById, orderScore),
                    groups.findPopularIds(null, null, "%%", true, "manga", since, now, PageRequest.of(0, 10)).getContent());
                // V21 places manga below hobby-goods; existing manga leaves are now the third level.
                var hobbyFirst = groups.findPopularIds(null, null, "%%", true, "hobby-goods", since, now,
                    PageRequest.of(0, 2));
                var hobbySecond = groups.findPopularIds(null, null, "%%", true, "hobby-goods", since, now,
                    PageRequest.of(1, 2));
                assertEquals(List.of(tieByTime, tieById), hobbyFirst.getContent());
                assertEquals(List.of(orderScore, favoriteScore), hobbySecond.getContent());
                assertEquals(5, hobbyFirst.getTotalElements());
                assertEquals(5, hobbySecond.getTotalElements());
                assertEquals(3, hobbyFirst.getTotalPages());
                var manga = groups.findPopularIds(null, null, "%%", true, "manga", since, now,
                    PageRequest.of(0, 10));
                assertEquals(List.of(tieByTime, tieById, orderScore), manga.getContent());
                assertEquals(3, manga.getTotalElements());
                var onePiece = groups.findPopularIds(null, null, "%%", true, "manga-one-piece", since, now,
                    PageRequest.of(0, 10));
                assertEquals(List.of(tieByTime, orderScore), onePiece.getContent());
                assertEquals(2, onePiece.getTotalElements());
                assertEquals(List.of(tieById, orderScore, favoriteScore, invalidOrders),
                    groups.findPopularIds(null, "ORDER", "%%", true, null, since, now, PageRequest.of(0, 10)).getContent());
                var combined = groups.findPopularIds(null, "ORDER", "%alpha%", false, "manga", since, now,
                    PageRequest.of(0, 10));
                assertEquals(List.of(tieById, orderScore), combined.getContent());
                assertEquals(2, combined.getTotalElements());
            }
        }
    }

    private static void insertGroup(Statement sql, UUID id, UUID leader, String title, String category,
            String type, Instant createdAt, Instant now) throws Exception {
        sql.executeUpdate("""
            insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type,category_id,created_at)
            values ('%s','%s','%s','RECRUITING','%s','%s','%s','%s','%s')
            """.formatted(id, title, leader, now.minusSeconds(86400), now.plusSeconds(86400), type, category, createdAt));
        sql.executeUpdate("""
            insert into products(id,group_buy_id,name,unit_price,stock_quantity)
            values ('%s','%s','Item',100,10)
            """.formatted(UUID.randomUUID(), id));
    }

    private static void insertFavorite(Statement sql, UUID group, UUID buyer) throws Exception {
        sql.executeUpdate("insert into group_buy_favorites(id,user_id,group_buy_id) values ('"
            + UUID.randomUUID() + "','" + buyer + "','" + group + "')");
    }

    private static void insertOrder(Statement sql, UUID group, UUID participant, String status,
            Instant createdAt, Instant deadline) throws Exception {
        String paymentDeadline = deadline == null ? "NULL" : "'" + deadline + "'";
        sql.executeUpdate("""
            insert into orders(id,group_buy_id,participant_id,status,total_amount,created_at,payment_deadline)
            values ('%s','%s','%s','%s',100,'%s',%s)
            """.formatted(UUID.randomUUID(), group, participant, status, createdAt, paymentDeadline));
    }
}
