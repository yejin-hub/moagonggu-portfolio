package com.moagonggu.backend.order;

import static org.junit.jupiter.api.Assertions.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyLogistics;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.Shipment;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.DeliveryMethod;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.LogisticsStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.RecipientStatus;
import com.moagonggu.backend.domain.enums.ShipmentStatus;
import com.moagonggu.backend.domain.enums.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RecipientStateTests {
    @Test
    void exclusionAndLateApprovalPreserveTheOrderAndSubmissionRevision() {
        User leader = new User("leader@example.test", "Leader", null, UserStatus.ACTIVE);
        User member = new User("member@example.test", "Member", null, UserStatus.ACTIVE);
        UUID leaderId = UUID.randomUUID();
        ReflectionTestUtils.setField(leader, "id", leaderId);
        GroupBuy group = new GroupBuy("Group", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
        GroupBuyOrder order = new GroupBuyOrder(group, member, OrderStatus.CONFIRMED, BigDecimal.valueOf(5000));
        Shipment shipment = new Shipment(order, ShipmentStatus.PREPARING);

        shipment.excludeFromSettlement(leaderId, "배송지 미제출", Instant.now());
        assertEquals(RecipientStatus.SETTLEMENT_EXCLUDED, shipment.getRecipientStatus());
        assertEquals(OrderStatus.CONFIRMED, order.getStatus());
        assertEquals(BigDecimal.valueOf(5000), order.getTotalAmount());

        shipment.allowLateSubmission();
        shipment.updateRecipient(DeliveryMethod.HOME, "TEST RECIPIENT", "00000000000", "00000",
            "TEST ADDRESS", "TEST UNIT", null, null, null);
        shipment.markRecipientSubmitted(Instant.now(), false);
        assertEquals(RecipientStatus.SUBMITTED, shipment.getRecipientStatus());
        assertEquals(1, shipment.getRecipientRevision());
        assertNull(shipment.getSettlementExcludedAt());
    }

    @Test
    void recipientDeadlineRequiresDomesticArrival() {
        User leader = new User("leader@example.test", "Leader", null, UserStatus.ACTIVE);
        UUID leaderId = UUID.randomUUID();
        ReflectionTestUtils.setField(leader, "id", leaderId);
        GroupBuy group = new GroupBuy("Group", null, leader, GroupBuyStatus.CLOSED,
            Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), GroupBuyType.ORDER);
        GroupBuyLogistics logistics = new GroupBuyLogistics(group);
        assertThrows(IllegalStateException.class, () -> logistics.setRecipientDeadline(Instant.now().plusSeconds(3600)));
        logistics.advance(LogisticsStatus.EXTERNAL_ORDERED, leaderId, Instant.now());
        logistics.advance(LogisticsStatus.INTERNATIONAL_SHIPPING, leaderId, Instant.now());
        logistics.advance(LogisticsStatus.ARRIVED, leaderId, Instant.now());
        Instant deadline = Instant.now().plusSeconds(3600);
        logistics.setRecipientDeadline(deadline);
        assertEquals(deadline, logistics.getRecipientDeadline());
    }
}
