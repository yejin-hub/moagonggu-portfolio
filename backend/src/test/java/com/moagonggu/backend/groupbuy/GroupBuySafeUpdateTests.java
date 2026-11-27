package com.moagonggu.backend.groupbuy;

import static com.moagonggu.backend.groupbuy.GroupBuyDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.storage.ImageService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

class GroupBuySafeUpdateTests {
    private final GroupBuyRepository groups=mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders=mock(GroupBuyOrderRepository.class);
    private final ProductRepository products=mock(ProductRepository.class);
    private final CurrentUserResolver users=mock(CurrentUserResolver.class);
    private final ImageService images=mock(ImageService.class);
    private final CategoryRepository categories=mock(CategoryRepository.class);
    private final GroupBuyService service=new GroupBuyService(groups,orders,products,users,mock(UserRepository.class),images,categories);
    private final Authentication auth=mock(Authentication.class);
    private final UUID groupId=UUID.randomUUID(),productId=UUID.randomUUID(),ownerId=UUID.randomUUID();
    private final Instant start=Instant.parse("2020-01-01T00:00:12Z");
    private User owner;
    private GroupBuy group;
    private Product product;
    private GroupBuyOrder existingOrder;
    private OrderItem existingItem;

    @BeforeEach
    void setup() {
        owner=mock(User.class); when(owner.getId()).thenReturn(ownerId);
        group=spy(new GroupBuy("Group","Details",owner,GroupBuyStatus.RECRUITING,start,Instant.now().minusSeconds(60),GroupBuyType.ORDER));
        doReturn(groupId).when(group).getId();
        group.configureBank("TEST BANK","0000000000","TEST HOLDER",24);
        product=spy(new Product(group,"Product","Description",BigDecimal.TEN,5,null));
        doReturn(productId).when(product).getId();
        product.setImageUrl("https://example.com/original.png");product.reserve(2);
        existingOrder=new GroupBuyOrder(group,mock(User.class),OrderStatus.PENDING,new BigDecimal("20"));
        existingOrder.snapshotPayment(Instant.now().minusSeconds(120));
        existingItem=new OrderItem(existingOrder,product,2,BigDecimal.TEN);
        when(users.requireConfigured(auth)).thenReturn(owner);
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(groupId)).thenReturn(List.of(product));
        when(products.lockByGroupBuyIdOrderById(groupId)).thenReturn(List.of(product));
        when(orders.existsByGroupBuy_Id(groupId)).thenReturn(true);
    }
    private UpdateProductRequest item(UUID id,String name,BigDecimal price,int stock) {
        return new UpdateProductRequest(id,name,"Description",price,stock,null,null,false);
    }
    private UpdateRequest request(Instant end,List<UpdateProductRequest> items) {
        return new UpdateRequest("Group","Details",GroupBuyType.ORDER,start,end,items,null,false);
    }
    private UpdateRequest stock(int stock) {
        return request(group.getRecruitmentEndsAt(),List.of(item(productId,"Product",BigDecimal.TEN,stock)));
    }

    @Test
    void stockIncreaseWithOrdersPreservesAllOrderAndImageDataAndDoesNotReopen() {
        Instant deadline=existingOrder.getPaymentDeadline(),end=group.getRecruitmentEndsAt();
        service.update(groupId,stock(9),auth);
        assertEquals(9,product.getStockQuantity());assertEquals(2,product.getReservedQuantity());
        assertEquals(end,group.getRecruitmentEndsAt());assertTrue(end.isBefore(Instant.now()));
        assertEquals(GroupBuyStatus.RECRUITING,group.getStatus());
        assertEquals(new BigDecimal("20"),existingOrder.getTotalAmount());
        assertEquals(deadline,existingOrder.getPaymentDeadline());assertEquals(OrderStatus.PENDING,existingOrder.getStatus());
        assertEquals(2,existingItem.getQuantity());assertEquals(BigDecimal.TEN,existingItem.getUnitPrice());
        assertEquals("https://example.com/original.png",product.getImageUrl());assertEquals(product.getImageUrl(),existingItem.getSnapshotImage());
        var sequence=inOrder(groups,products);
        sequence.verify(groups).lockActiveById(groupId);
        sequence.verify(products).lockByGroupBuyIdOrderById(groupId);
        verify(products,never()).findByGroupBuyIdOrderByCreatedAtAscIdAsc(groupId);
        verify(products,never()).deleteAll(any());verifyNoInteractions(images);
    }

    @Test
    void reductionsPriceNameIdDeletionAndNewProductsAreRejected() {
        var end=group.getRecruitmentEndsAt();
        List<UpdateRequest> invalid=List.of(stock(4),
            request(end,List.of(item(productId,"Product",BigDecimal.ONE,6))),
            request(end,List.of(item(productId,"Changed",BigDecimal.TEN,6))),
            request(end,List.of(item(UUID.randomUUID(),"Product",BigDecimal.TEN,6))),
            request(end,List.of()),
            request(end,List.of(item(productId,"Product",BigDecimal.TEN,6),item(null,"New",BigDecimal.ONE,2))));
        for(var change:invalid) assertThrows(ResponseStatusException.class,() -> service.update(groupId,change,auth));
        assertEquals(5,product.getStockQuantity());assertEquals(2,product.getReservedQuantity());
        verify(products,never()).deleteAll(any());verifyNoInteractions(images);
    }

    @Test
    void productAndCoverImageChangesAreBlocked() {
        var replacement=new UpdateProductRequest(productId,"Product","Description",BigDecimal.TEN,6,null,UUID.randomUUID(),false);
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,request(group.getRecruitmentEndsAt(),List.of(replacement)),auth));
        var normal=stock(6);
        var cover=new UpdateRequest(normal.title(),normal.description(),normal.type(),normal.recruitmentStartsAt(),normal.recruitmentEndsAt(),normal.products(),UUID.randomUUID(),false);
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,cover,auth));
        assertEquals(5,product.getStockQuantity());verifyNoInteractions(images);
    }

    @Test
    void validatesAllProductsBeforeIncreasingAnyStockAndRejectsStaleReduction() {
        Product second=spy(new Product(group,"Second","Description",BigDecimal.TEN,4,null));
        UUID secondId=UUID.randomUUID();doReturn(secondId).when(second).getId();
        when(products.lockByGroupBuyIdOrderById(groupId)).thenReturn(List.of(product,second));
        var invalid=request(group.getRecruitmentEndsAt(),List.of(item(productId,"Product",BigDecimal.TEN,8),item(secondId,"Second",BigDecimal.ONE,5)));
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,invalid,auth));
        assertEquals(5,product.getStockQuantity());assertEquals(4,second.getStockQuantity());
        var duplicate=request(group.getRecruitmentEndsAt(),List.of(item(productId,"Product",BigDecimal.TEN,8),item(productId,"Product",BigDecimal.TEN,8)));
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,duplicate,auth));
        when(products.lockByGroupBuyIdOrderById(groupId)).thenReturn(List.of(product));
        service.update(groupId,stock(9),auth);
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,stock(8),auth));
        assertEquals(9,product.getStockQuantity());assertEquals(2,product.getReservedQuantity());
    }

    @Test
    void timeClosedRecruitingGroupCanExtendWithoutReactivatingCancelledOrders() {
        Instant future=Instant.now().plusSeconds(3600),deadline=existingOrder.getPaymentDeadline();
        existingOrder.cancelPayment("Previous cancellation",Instant.now());
        service.update(groupId,request(future,List.of(item(productId,"Product",BigDecimal.TEN,5))),auth);
        assertEquals(future,group.getRecruitmentEndsAt());assertEquals(start,group.getRecruitmentStartsAt());
        assertEquals(GroupBuyStatus.RECRUITING,group.getStatus());assertTrue(Instant.now().isBefore(group.getRecruitmentEndsAt()));
        assertEquals(OrderStatus.CANCELLED,existingOrder.getStatus());assertEquals(deadline,existingOrder.getPaymentDeadline());
    }

    @Test
    void startChangeShorteningAndTerminalGroupRevivalAreRejected() {
        var normal=stock(6);
        var changedStart=new UpdateRequest(normal.title(),normal.description(),normal.type(),start.plusSeconds(1),normal.recruitmentEndsAt(),normal.products(),null,false);
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,changedStart,auth));
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,request(group.getRecruitmentEndsAt().minusSeconds(60),normal.products()),auth));
        for(var status:List.of(GroupBuyStatus.CLOSED,GroupBuyStatus.CANCELLED,GroupBuyStatus.FULL)) {
            doReturn(status).when(group).getStatus();
            assertThrows(ResponseStatusException.class,() -> service.update(groupId,request(Instant.now().plusSeconds(3600),normal.products()),auth));
        }
        assertEquals(5,product.getStockQuantity());
    }

    @Test
    void deletedGroupAndAnotherOwnerCannotModifyInventory() {
        when(groups.lockActiveById(groupId)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class,() -> service.update(groupId,stock(6),auth));
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(owner.getId()).thenReturn(UUID.randomUUID());
        User other=mock(User.class);when(other.getId()).thenReturn(UUID.randomUUID());
        when(users.requireConfigured(auth)).thenReturn(other);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> service.update(groupId,stock(6),auth));
        assertEquals(5,product.getStockQuantity());
    }

    @Test
    void confirmedAndLegacyPendingOrdersAreNotChangedByExtensionAndStockIncrease() {
        var legacy=new GroupBuyOrder(group,mock(User.class),OrderStatus.PENDING,BigDecimal.TEN);
        existingOrder.confirmPayment();
        var deadline=existingOrder.getPaymentDeadline();
        service.update(groupId,request(Instant.now().plusSeconds(3600),List.of(item(productId,"Product",BigDecimal.TEN,8))),auth);
        assertEquals(OrderStatus.CONFIRMED,existingOrder.getStatus());assertEquals(deadline,existingOrder.getPaymentDeadline());
        assertEquals(OrderStatus.PENDING,legacy.getStatus());assertNull(legacy.getPaymentDeadline());
        verifyNoInteractions(images);
    }

    @Test
    void editPolicyIsOwnerOnlyAndKeepsCancelledOrderHistoryRestricted() {
        assertTrue(service.editPolicy(groupId,auth).inventoryOnly());assertTrue(service.editPolicy(groupId,auth).canExtendRecruitment());
        doReturn(GroupBuyStatus.CLOSED).when(group).getStatus();assertFalse(service.editPolicy(groupId,auth).canExtendRecruitment());
        User other=mock(User.class);when(other.getId()).thenReturn(UUID.randomUUID());when(users.requireConfigured(auth)).thenReturn(other);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> service.editPolicy(groupId,auth));
    }

    @Test
    void updateLoadsProductsWithWriteLockBeforeReadingStock() throws Exception {
        assertEquals(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE,ProductRepository.class
            .getMethod("lockByGroupBuyIdOrderById",UUID.class).getAnnotation(org.springframework.data.jpa.repository.Lock.class).value());
        assertNotNull(GroupBuyService.class.getMethod("update",UUID.class,UpdateRequest.class,Authentication.class)
            .getAnnotation(org.springframework.transaction.annotation.Transactional.class));
    }

    @Test
    void categoryChangesDoNotTouchExistingOrdersAndOldClientsPreserveCategory() {
        group.setCategoryId("manga");
        service.update(groupId,stock(5),auth);
        assertEquals("manga",group.getCategoryId());
        when(categories.findById("game")).thenReturn(Optional.of(new Category("game","게임",null,30)));
        var original=stock(5);var deadline=existingOrder.getPaymentDeadline();
        var request=new UpdateRequest(original.title(),original.description(),original.type(),original.recruitmentStartsAt(),original.recruitmentEndsAt(),original.products(),null,false,"game");
        service.update(groupId,request,auth);
        assertEquals("game",group.getCategoryId());assertEquals(deadline,existingOrder.getPaymentDeadline());assertEquals(OrderStatus.PENDING,existingOrder.getStatus());
        assertEquals(new BigDecimal("20"),existingOrder.getTotalAmount());assertEquals("https://example.com/original.png",existingItem.getSnapshotImage());
        assertEquals(2,product.getReservedQuantity());
    }
    @Test
    void purchaseOriginUpdatesWithOrdersAndOldRequestsPreserveIt() {
        var original=stock(5);
        var overseas=new UpdateRequest(original.title(),original.description(),original.type(),
            original.recruitmentStartsAt(),original.recruitmentEndsAt(),original.products(),null,false,null,
            PurchaseType.OVERSEAS," 일본 ");
        service.update(groupId,overseas,auth);
        assertEquals(PurchaseType.OVERSEAS,group.getPurchaseType());
        assertEquals("일본",group.getPurchaseCountry());
        service.update(groupId,original,auth);
        assertEquals(PurchaseType.OVERSEAS,group.getPurchaseType());
        assertEquals("일본",group.getPurchaseCountry());
        var domestic=new UpdateRequest(original.title(),original.description(),original.type(),
            original.recruitmentStartsAt(),original.recruitmentEndsAt(),original.products(),null,false,null,
            PurchaseType.DOMESTIC,"일본");
        service.update(groupId,domestic,auth);
        assertEquals(PurchaseType.DOMESTIC,group.getPurchaseType());
        assertNull(group.getPurchaseCountry());
        var missingCountry=new UpdateRequest(original.title(),original.description(),original.type(),
            original.recruitmentStartsAt(),original.recruitmentEndsAt(),original.products(),null,false,null,
            PurchaseType.OVERSEAS,null);
        assertEquals(HttpStatus.BAD_REQUEST,assertThrows(ResponseStatusException.class,
            () -> service.update(groupId,missingCountry,auth)).getStatusCode());
    }
}
