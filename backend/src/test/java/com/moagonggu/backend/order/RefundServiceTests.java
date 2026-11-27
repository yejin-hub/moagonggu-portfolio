package com.moagonggu.backend.order;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class RefundServiceTests {
    final GroupBuyOrderRepository orders=mock(GroupBuyOrderRepository.class);
    final RefundRequestRepository refunds=mock(RefundRequestRepository.class);
    final GroupBuyRepository groups=mock(GroupBuyRepository.class);
    final ProductRepository products=mock(ProductRepository.class);
    final OrderItemRepository items=mock(OrderItemRepository.class);
    final ShipmentRepository shipments=mock(ShipmentRepository.class);
    final CurrentUserResolver users=mock(CurrentUserResolver.class);
    final Authentication auth=mock(Authentication.class);
    final User participant=mock(User.class),leader=mock(User.class),other=mock(User.class);
    final UUID orderId=UUID.randomUUID(),groupId=UUID.randomUUID();
    RefundAccountCipher cipher;
    RefundService service;
    GroupBuyOrder order;
    Product first,second;
    AtomicReference<RefundRequest> stored=new AtomicReference<>();
    @BeforeEach void setup(){
        byte[] key=new byte[32];new java.security.SecureRandom().nextBytes(key);cipher=new RefundAccountCipher(true,Base64.getEncoder().encodeToString(key),"unit-test");
        when(participant.getId()).thenReturn(UUID.randomUUID());when(participant.getDisplayName()).thenReturn("Test participant");when(leader.getId()).thenReturn(UUID.randomUUID());when(other.getId()).thenReturn(UUID.randomUUID());
        var group=new GroupBuy("Test",null,leader,GroupBuyStatus.RECRUITING,Instant.now().minusSeconds(60),Instant.now().plusSeconds(3600),GroupBuyType.ORDER);ReflectionTestUtils.setField(group,"id",groupId);
        order=new GroupBuyOrder(group,participant,OrderStatus.CONFIRMED,new BigDecimal("50.00"));ReflectionTestUtils.setField(order,"id",orderId);
        first=new Product(group,"First",null,BigDecimal.TEN,10,null);second=new Product(group,"Second",null,BigDecimal.TEN,10,null);
        ReflectionTestUtils.setField(first,"id",UUID.randomUUID());ReflectionTestUtils.setField(second,"id",UUID.randomUUID());first.reserve(2);second.reserve(3);
        when(orders.lockById(orderId)).thenReturn(Optional.of(order));when(orders.findById(orderId)).thenReturn(Optional.of(order));when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(users.requireConfigured(auth)).thenReturn(participant);
        when(refunds.findByOrder_Id(orderId)).thenAnswer(call->Optional.ofNullable(stored.get()));
        when(refunds.save(any())).thenAnswer(call->{RefundRequest value=call.getArgument(0);ReflectionTestUtils.setField(value,"id",UUID.randomUUID());stored.set(value);return value;});
        Shipment shipment=mock(Shipment.class);when(shipment.getStatus()).thenReturn(ShipmentStatus.PREPARING);when(shipments.findByOrder_Id(orderId)).thenReturn(Optional.of(shipment));
        when(items.findByOrder_IdOrderByProduct_IdAsc(orderId)).thenReturn(List.of(new OrderItem(order,first,2,BigDecimal.TEN),new OrderItem(order,second,3,BigDecimal.TEN)));
        when(products.lockAllByIdInOrderById(anyCollection())).thenReturn(List.of(first,second));
        var orderService=new OrderService(groups,orders,products,items,shipments,users,
            mock(com.moagonggu.backend.notification.MemberNotificationService.class));
        service=new RefundService(orders,refunds,groups,shipments,users,cipher,orderService);
    }
    RefundService.Create request(){return new RefundService.Create("TEST BANK","0000000000","TEST HOLDER","Test refund reason");}
    @Test void confirmedRefundWaitsForReviewAndTransferThenReleasesExactlyOnceAndErasesAccount(){
        var created=service.create(orderId,request(),auth);assertEquals(RefundRequest.Status.REQUESTED,created.refund().status());
        assertEquals(OrderStatus.CONFIRMED,order.getStatus());assertEquals(2,first.getReservedQuantity());
        assertFalse(stored.get().getAccountCiphertext().contains("0000000000"));
        when(users.requireConfigured(auth)).thenReturn(leader);
        assertThrows(ResponseStatusException.class,()->service.complete(orderId,new RefundService.Decision("Recorded",true),auth));
        assertThrows(ResponseStatusException.class,()->service.review(orderId,new RefundService.Review(new BigDecimal("50"),false),auth));
        service.review(orderId,new RefundService.Review(new BigDecimal("50"),true),auth);
        assertThrows(ResponseStatusException.class,()->service.complete(orderId,new RefundService.Decision("Recorded",false),auth));
        var completed=service.complete(orderId,new RefundService.Decision("Manual transfer verified",true),auth);
        assertEquals(RefundRequest.Status.COMPLETED,completed.status());assertTrue(completed.transferAcknowledged());assertEquals(leader.getId(),completed.processedBy());
        assertEquals(OrderStatus.CANCELLED,order.getStatus());assertEquals(0,first.getReservedQuantity());assertEquals(0,second.getReservedQuantity());
        assertNull(stored.get().getAccountCiphertext());assertNull(stored.get().getAccountKeyId());
        assertThrows(ResponseStatusException.class,()->service.complete(orderId,new RefundService.Decision("Repeated",true),auth));
        assertThrows(ResponseStatusException.class,()->service.review(orderId,new RefundService.Review(new BigDecimal("50"),true),auth));
        assertEquals(0,first.getReservedQuantity());verify(orders,never()).delete(any());
    }
    @Test void cancelledLatePaymentNeedsManualReceiptAndNeverReleasesInventoryAgain(){
        ReflectionTestUtils.setField(order,"status",OrderStatus.CANCELLED);first.release(2);second.release(3);
        service.create(orderId,request(),auth);assertTrue(stored.get().isLatePayment());
        when(users.requireConfigured(auth)).thenReturn(leader);
        assertThrows(ResponseStatusException.class,()->service.complete(orderId,new RefundService.Decision("Not verified",true),auth));
        assertThrows(ResponseStatusException.class,()->service.review(orderId,new RefundService.Review(new BigDecimal("51"),true),auth));
        service.review(orderId,new RefundService.Review(new BigDecimal("20"),true),auth);
        service.complete(orderId,new RefundService.Decision("Late deposit returned manually",true),auth);
        assertEquals(0,first.getReservedQuantity());assertEquals(0,second.getReservedQuantity());assertEquals(OrderStatus.CANCELLED,order.getStatus());verifyNoInteractions(products);
    }
    @Test void unconfirmedAndDuplicateAndPartialConfirmedRefundsAreRejected(){
        ReflectionTestUtils.setField(order,"status",OrderStatus.PENDING);assertThrows(ResponseStatusException.class,()->service.create(orderId,request(),auth));
        ReflectionTestUtils.setField(order,"status",OrderStatus.CONFIRMED);service.create(orderId,request(),auth);
        assertThrows(ResponseStatusException.class,()->service.create(orderId,request(),auth));
        when(users.requireConfigured(auth)).thenReturn(leader);assertThrows(ResponseStatusException.class,()->service.review(orderId,new RefundService.Review(BigDecimal.TEN,true),auth));
        assertEquals(OrderStatus.CONFIRMED,order.getStatus());assertEquals(2,first.getReservedQuantity());
    }
    @Test void otherUsersCannotReadAccountsOrRequestOrProcessRefunds(){
        service.create(orderId,request(),auth);
        when(users.requireConfigured(auth)).thenReturn(other);
        assertThrows(ResponseStatusException.class,()->service.detail(orderId,auth));assertThrows(ResponseStatusException.class,()->service.create(orderId,request(),auth));
        assertThrows(ResponseStatusException.class,()->service.list(groupId,auth));assertThrows(ResponseStatusException.class,()->service.review(orderId,new RefundService.Review(new BigDecimal("50"),true),auth));
        when(users.requireConfigured(auth)).thenReturn(leader);assertEquals("0000000000",service.detail(orderId,auth).account().accountNumber());
        when(users.requireConfigured(auth)).thenReturn(participant);assertEquals("0000000000",service.detail(orderId,auth).account().accountNumber());
        assertThrows(ResponseStatusException.class,()->service.complete(orderId,new RefundService.Decision("No",true),auth));
    }
    @Test void rejectionKeepsConfirmedOrderAndReservationAndPurgesAccount(){
        service.create(orderId,request(),auth);when(users.requireConfigured(auth)).thenReturn(leader);
        service.reject(orderId,new RefundService.Decision("Insufficient grounds",false),auth);
        assertEquals(RefundRequest.Status.REJECTED,stored.get().getStatus());assertNull(stored.get().getAccountCiphertext());
        assertEquals(OrderStatus.CONFIRMED,order.getStatus());assertEquals(2,first.getReservedQuantity());
        assertThrows(ResponseStatusException.class,()->service.reject(orderId,new RefundService.Decision("Again",false),auth));
    }
    @Test void missingEncryptionFailsClosedAndNeverSavesAccount(){
        var disabled=new RefundAccountCipher(false,"","");var blocked=new RefundService(orders,refunds,groups,shipments,users,disabled,mock(OrderService.class));
        var failure=assertThrows(ResponseStatusException.class,()->blocked.create(orderId,request(),auth));assertEquals(503,failure.getStatusCode().value());verify(refunds,never()).save(any());assertNull(stored.get());
    }
    @Test void cipherAuthenticatesOrderAndRandomizesNonceAndRedactsToString(){
        var account=new RefundAccountCipher.Account("TEST BANK","0000000000","TEST HOLDER");
        String one=cipher.encrypt(orderId,account),two=cipher.encrypt(orderId,account);assertNotEquals(one,two);assertEquals(account,cipher.decrypt(orderId,"unit-test",one));
        assertThrows(IllegalStateException.class,()->cipher.decrypt(UUID.randomUUID(),"unit-test",one));
        byte[] corrupted=Base64.getDecoder().decode(one);corrupted[corrupted.length-1]^=1;assertThrows(IllegalStateException.class,()->cipher.decrypt(orderId,"unit-test",Base64.getEncoder().encodeToString(corrupted)));
        assertFalse(account.toString().contains("0000000000"));assertFalse(request().toString().contains("0000000000"));
        assertThrows(IllegalStateException.class,()->new RefundAccountCipher(true,"","invalid"));
    }
    @Test void refundMutationsUseTransactionalOrderLock()throws Exception{
        for(String method:List.of("create","review","complete","reject")){
            Class<?> requestType=switch(method){case "create"->RefundService.Create.class;case "review"->RefundService.Review.class;default->RefundService.Decision.class;};
            assertNotNull(RefundService.class.getMethod(method,UUID.class,requestType,Authentication.class).getAnnotation(org.springframework.transaction.annotation.Transactional.class));
        }
    }
    @Test void expiredAccountsAreErasedWithoutChangingRefundOrStock(){
        service.create(orderId,request(),auth);ReflectionTestUtils.setField(stored.get(),"createdAt",Instant.now().minusSeconds(31L*86400));
        service.eraseExpiredAccount(orderId,Instant.now().minusSeconds(30L*86400));
        assertNull(stored.get().getAccountCiphertext());assertEquals(RefundRequest.Status.REQUESTED,stored.get().getStatus());assertEquals(2,first.getReservedQuantity());
    }
}
