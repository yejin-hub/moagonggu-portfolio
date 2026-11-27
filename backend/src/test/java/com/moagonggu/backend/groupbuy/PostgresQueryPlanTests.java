package com.moagonggu.backend.groupbuy;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Reproducible EXPLAIN benchmark against a disposable PostgreSQL database only. */
class PostgresQueryPlanTests {
    @Test
    void compareSearchAndOrderHistoryPlans() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            String url = postgres.getJdbcUrl(), user = postgres.getUsername(), password = postgres.getPassword();
            Flyway baseline = Flyway.configure().dataSource(url, user, password)
                .locations("classpath:db/migration").target("19")
                .baselineOnMigrate(false).cleanDisabled(true).load();
            assertEquals(19, baseline.migrate().migrationsExecuted);
            try (var connection = DriverManager.getConnection(url, user, password);
                 var statement = connection.createStatement()) {
                UUID leader = UUID.randomUUID(), participant = UUID.randomUUID();
                statement.executeUpdate("insert into users(id,display_name,status) values ('" + leader + "','Benchmark leader','ACTIVE'),('" + participant + "','Benchmark participant','ACTIVE')");
                statement.executeUpdate("""
                    insert into group_buys(id,title,leader_id,status,recruitment_starts_at,recruitment_ends_at,type,created_at)
                    select gen_random_uuid(), case when n %% 100 = 0 then 'Special widget ' || n else 'Ordinary item ' || n end,
                           '%s','RECRUITING',now()-interval '1 hour',now()+interval '1 day','ORDER',now()-(n*interval '1 second')
                    from generate_series(1,50000) n
                    """.formatted(leader));
                statement.executeUpdate("""
                    insert into orders(id,group_buy_id,participant_id,status,total_amount,created_at)
                    select gen_random_uuid(),id,'%s','PENDING',10,created_at
                    from group_buys order by created_at desc limit 30000
                    """.formatted(participant));
                statement.execute("ANALYZE group_buys");
                statement.execute("ANALYZE orders");
                assertEquals(50000, count(statement, "group_buys"));
                assertEquals(30000, count(statement, "orders"));

                String search = """
                    select id from group_buys
                    where deleted_at is null and status <> 'CANCELLED' and lower(title) like '%special%'
                    order by created_at desc,id desc limit 20
                    """;
                String searchCount = """
                    select count(*) from group_buys
                    where deleted_at is null and status <> 'CANCELLED' and lower(title) like '%special%'
                    """;
                String history = "select id from orders where participant_id='" + participant + "' order by created_at desc";
                List<UUID> searchBefore = ids(statement, search);
                long matchesBefore = countQuery(statement, searchCount);
                List<UUID> historyBefore = ids(statement, history);
                assertEquals(20, searchBefore.size());
                assertEquals(500, matchesBefore);
                assertEquals(30000, historyBefore.size());
                printPlan(statement, "before search page", search);
                printPlan(statement, "before search count", searchCount);
                printPlan(statement, "before order history", history);

                Flyway upgraded = Flyway.configure().dataSource(url, user, password)
                    .locations("classpath:db/migration").target("20")
                    .baselineOnMigrate(false).cleanDisabled(true).load();
                assertEquals(1, upgraded.migrate().migrationsExecuted);
                upgraded.validate();
                statement.execute("ANALYZE group_buys");
                assertEquals(searchBefore, ids(statement, search));
                assertEquals(matchesBefore, countQuery(statement, searchCount));
                assertEquals(historyBefore, ids(statement, history));
                printPlan(statement, "after search page", search);
                printPlan(statement, "after search count", searchCount);
                printPlan(statement, "after order history", history);
            }
        }
    }

    private long count(java.sql.Statement statement, String table) throws SQLException {
        try (var rows = statement.executeQuery("select count(*) from " + table)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private long countQuery(java.sql.Statement statement, String sql) throws SQLException {
        try (var rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private List<UUID> ids(java.sql.Statement statement, String sql) throws SQLException {
        List<UUID> result = new ArrayList<>();
        try (var rows = statement.executeQuery(sql)) {
            while (rows.next()) result.add(rows.getObject(1, UUID.class));
        }
        return result;
    }

    private void printPlan(java.sql.Statement statement, String label, String sql) throws SQLException {
        explain(statement, sql); // warm the same query before measuring
        List<Double> samples = new ArrayList<>();
        List<String> lines = List.of();
        for (int run = 0; run < 3; run++) {
            lines = explain(statement, sql);
            String time = lines.stream().filter(line -> line.startsWith("Execution Time:")).findFirst().orElseThrow();
            samples.add(Double.parseDouble(time.substring("Execution Time:".length(), time.length() - " ms".length()).trim()));
        }
        List<Double> sorted = samples.stream().sorted().toList();
        System.out.println("QUERY PLAN " + label + " median_ms=" + sorted.get(1) + " samples_ms=" + samples
            + "\n" + String.join("\n", lines));
    }

    private List<String> explain(java.sql.Statement statement, String sql) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (var rows = statement.executeQuery("EXPLAIN (ANALYZE, BUFFERS) " + sql)) {
            while (rows.next()) lines.add(rows.getString(1));
        }
        return lines;
    }
}
