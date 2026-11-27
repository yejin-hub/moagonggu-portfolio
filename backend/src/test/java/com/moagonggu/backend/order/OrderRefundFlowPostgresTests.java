package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.moagonggu.backend.auth.EmailAuthenticationToken;
import com.moagonggu.backend.auth.MemberPrincipal;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.groupbuy.*;
import com.moagonggu.backend.notification.MemberNotificationService;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.storage.ImageService;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Exercises real services and repositories only against this test's disposable PostgreSQL container. */
class OrderRefundFlowPostgresTests {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = GroupBuyOrder.class)
    @EnableJpaRepositories(basePackageClasses = GroupBuyOrderRepository.class)
    @Import({GroupBuyService.class, OrderService.class, SecondPaymentService.class, RefundService.class,
        RefundAccountCipher.class, CurrentUserResolver.class, RecruitmentState.class})
    static class DatabaseConfig {
        @Bean ImageService imageService() { return mock(ImageService.class); }
        @Bean MemberNotificationService notifications() { return mock(MemberNotificationService.class); }
    }

    @Test
    void orderThroughSecondPaymentAndRefundReleasesStockAndErasesAccount() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:16-alpine")) {
            postgres.start();
            String url = postgres.getJdbcUrl();
            String user = postgres.getUsername();
            String password = postgres.getPassword();
            assertEquals(0, scalar(url, user, password,
                "select count(*) from information_schema.tables where table_schema='public'"));
            Flyway.configure().dataSource(url, user, password).locations("classpath:db/migration")
                .baselineOnMigrate(false).cleanDisabled(true).load().migrate();

            UUID leaderId = UUID.randomUUID(), buyerId = UUID.randomUUID();
            try (var connection = DriverManager.getConnection(url, user, password);
                 var statement = connection.prepareStatement(
                     "insert into users(id,display_name,status,nickname_configured) values (?,?,'ACTIVE',true)")) {
                for (var entry : List.of(new Object[]{leaderId, "Leader"}, new Object[]{buyerId, "Buyer"})) {
                    statement.setObject(1, entry[0]);
                    statement.setString(2, (String) entry[1]);
                    statement.executeUpdate();
                }
            }
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            try (var context = new SpringApplicationBuilder(DatabaseConfig.class).web(WebApplicationType.NONE).run(
                    "--spring.config.name=postgres-container-only",
                    "--spring.datasource.url=" + url,
                    "--spring.datasource.username=" + user,
                    "--spring.datasource.password=" + password,
                    "--spring.jpa.hibernate.ddl-auto=validate",
                    "--spring.flyway.enabled=false",
                    "--refunds.enabled=true",
                    "--refunds.account-key-base64=" + Base64.getEncoder().encodeToString(key),
                    "--refunds.account-key-id=integration-test",
                    "--spring.main.banner-mode=off",
                    "--logging.level.root=WARN")) {
                var leader = auth(leaderId);
                var buyer = auth(buyerId);
                var groups = context.getBean(GroupBuyService.class);
                var orders = context.getBean(OrderService.class);
                var second = context.getBean(SecondPaymentService.class);
                var refunds = context.getBean(RefundService.class);

                var groupRequest = new GroupBuyDtos.CreateRequest("Flow test", null, GroupBuyType.ORDER,
                    Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600),
                    List.of(new GroupBuyDtos.ProductRequest("Item", null, new BigDecimal("50.00"), 10, null, null)),
                    null, UUID.randomUUID(), null, "Test bank", "0000000000", "Test holder");
                var group = groups.create(groupRequest, leader);
                UUID groupId = group.groupBuy().id(), productId = group.products().get(0).id();
                assertEquals(groupId, groups.create(groupRequest, leader).groupBuy().id());
                assertEquals(1, scalar(url, user, password, "select count(*) from group_buys where id=?", groupId));

                var orderRequest = new OrderDtos.CreateRequest(
                    List.of(new OrderDtos.ItemRequest(productId, 2)), null, null, null, null, null, UUID.randomUUID());
                assertThrows(ResponseStatusException.class, () -> orders.create(groupId, orderRequest, leader));
                var order = orders.create(groupId, orderRequest, buyer);
                UUID orderId = order.id();
                assertEquals(OrderStatus.PENDING, order.status());
                assertEquals(orderId, orders.create(groupId, orderRequest, buyer).id());
                assertEquals(1, scalar(url, user, password, "select count(*) from orders where group_buy_id=?", groupId));
                assertEquals(2, scalar(url, user, password, "select reserved_quantity from products where id=?", productId));
                assertThrows(ResponseStatusException.class, () -> orders.confirm(orderId, buyer));
                assertEquals(OrderStatus.CONFIRMED, orders.confirm(orderId, leader).status());

                second.advanceLogistics(groupId, LogisticsStatus.EXTERNAL_ORDERED, leader);
                second.advanceLogistics(groupId, LogisticsStatus.INTERNATIONAL_SHIPPING, leader);
                second.advanceLogistics(groupId, LogisticsStatus.ARRIVED, leader);
                second.submitRecipient(orderId, new SecondPaymentService.RecipientRequest(DeliveryMethod.HOME,
                    "TEST BUYER", "00000000000", "00000", "TEST ADDRESS", null, null, null, null), buyer);
                var paymentRequest = new SecondPaymentService.PublishRequest(1000, AllocationMethod.EQUAL,
                    List.of(), List.of(new SecondPaymentService.OrderCost(orderId, 0, List.of())), 24, null);
                assertThrows(ResponseStatusException.class, () -> second.publish(groupId, paymentRequest, buyer));
                second.publish(groupId, paymentRequest, leader);
                assertEquals(1, scalar(url, user, password, "select count(*) from second_payment_batches where group_buy_id=?", groupId));
                second.reportPayment(orderId, buyer);
                second.reportPayment(orderId, buyer);
                assertThrows(ResponseStatusException.class, () -> second.confirmPayment(orderId, buyer));
                assertEquals(SecondPaymentStatus.CONFIRMED, second.confirmPayment(orderId, leader).status());
                assertEquals(1, scalar(url, user, password, "select count(*) from second_payments where order_id=?", orderId));

                assertThrows(ResponseStatusException.class, () -> orders.cancel(orderId, buyer));
                var refundRequest = new RefundService.Create("TEST BANK", "0000000000", "TEST BUYER", "Test refund");
                assertThrows(ResponseStatusException.class, () -> refunds.create(orderId, refundRequest, leader));
                assertEquals(com.moagonggu.backend.domain.RefundRequest.Status.REQUESTED,
                    refunds.create(orderId, refundRequest, buyer).refund().status());
                assertThrows(ResponseStatusException.class, () -> refunds.create(orderId, refundRequest, buyer));
                assertEquals(1, scalar(url, user, password, "select count(*) from refund_requests where order_id=?", orderId));
                assertEquals(2, scalar(url, user, password, "select reserved_quantity from products where id=?", productId));
                assertThrows(ResponseStatusException.class, () -> refunds.review(orderId,
                    new RefundService.Review(new BigDecimal("100.00"), true), buyer));
                refunds.review(orderId, new RefundService.Review(new BigDecimal("100.00"), true), leader);
                refunds.complete(orderId, new RefundService.Decision("Transfer checked", true), leader);
                assertEquals(0, scalar(url, user, password, "select reserved_quantity from products where id=?", productId));
                assertEquals(OrderStatus.CANCELLED, orders.findMine(orderId, buyer).status());
                assertEquals(com.moagonggu.backend.domain.RefundRequest.Status.COMPLETED,
                    refunds.detail(orderId, buyer).refund().status());
                assertNull(refunds.detail(orderId, buyer).account());
                assertEquals(1, scalar(url, user, password,
                    "select count(*) from refund_requests where order_id=? and account_ciphertext is null and account_key_id is null", orderId));
            }
        }
    }

    private static EmailAuthenticationToken auth(UUID id) {
        return new EmailAuthenticationToken(new MemberPrincipal(id, "Test member"));
    }

    private static long scalar(String url, String user, String password, String sql, Object... values) throws Exception {
        try (var connection = DriverManager.getConnection(url, user, password);
             var statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) statement.setObject(index + 1, values[index]);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getLong(1);
            }
        }
    }
}
