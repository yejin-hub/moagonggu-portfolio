package com.moagonggu.backend.groupbuy;

import static com.moagonggu.backend.groupbuy.GroupBuyDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.GroupBuyProgressStatus;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.storage.ImageService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

class GroupBuyManagementTests {
    private final GroupBuyRepository groups = mock(GroupBuyRepository.class);
    private final GroupBuyOrderRepository orders = mock(GroupBuyOrderRepository.class);
    private final ProductRepository products = mock(ProductRepository.class);
    private final CurrentUserResolver users = mock(CurrentUserResolver.class);
    private final UserRepository members = mock(UserRepository.class);
    private final ImageService images = mock(ImageService.class);
    private final GroupBuyService service = new GroupBuyService(groups, orders, products, users, members, images, mock(com.moagonggu.backend.repository.CategoryRepository.class));
    private final Authentication authentication = mock(Authentication.class);
    private final UUID groupId = UUID.randomUUID();
    private final UUID ownerId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();
    private User owner;
    private GroupBuy group;
    private Product product;

    @BeforeEach
    void setup() {
        owner = mock(User.class);
        when(owner.getId()).thenReturn(ownerId);
        when(users.requireConfigured(authentication)).thenReturn(owner);
        User leader = mock(User.class);
        when(leader.getId()).thenReturn(ownerId);
        group = mock(GroupBuy.class);
        when(group.getId()).thenReturn(groupId);
        when(group.getLeader()).thenReturn(leader);
        when(group.getType()).thenReturn(GroupBuyType.ORDER);
        when(group.getStatus()).thenReturn(GroupBuyStatus.RECRUITING);
        when(group.getRecruitmentStartsAt()).thenReturn(Instant.parse("2099-01-01T00:00:00Z"));
        when(group.getRecruitmentEndsAt()).thenReturn(Instant.parse("2099-02-01T00:00:00Z"));
        when(group.getTitle()).thenReturn("Original title");
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group));
        when(orders.existsByGroupBuy_Id(groupId)).thenReturn(false);
        product = mock(Product.class);
        when(product.getId()).thenReturn(productId);
        when(product.getReservedQuantity()).thenReturn(0);
        when(product.getImageUrl()).thenReturn("https://storage.example/current.png");
        when(products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(groupId)).thenReturn(List.of(product));
        when(products.lockByGroupBuyIdOrderById(groupId)).thenReturn(List.of(product));
        when(products.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void publicStatusIsSoldOutOnlyWhenAllInventoryIsReservedAndReopensDynamically() {
        when(group.getRecruitmentStartsAt()).thenReturn(Instant.parse("2020-01-01T00:00:00Z"));
        when(group.getRecruitmentEndsAt()).thenReturn(Instant.parse("2099-02-01T00:00:00Z"));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        when(product.getAvailableQuantity()).thenReturn(0, 2);
        assertEquals(GroupBuyProgressStatus.SOLD_OUT, service.detail(groupId).groupBuy().progressStatus());
        assertEquals(GroupBuyProgressStatus.RECRUITING, service.detail(groupId).groupBuy().progressStatus());
    }

    @Test
    void ownerCanUpdateExistingGroupAndRetainProductImage() {
        UpdateRequest request = request(productId, BigDecimal.valueOf(12.50), 3);

        Detail result = service.update(groupId, request, authentication);

        verify(groups).lockActiveById(groupId);
        verify(group).update("Updated title", "Updated details", request.recruitmentStartsAt(),
            request.recruitmentEndsAt(), null);
        verify(product).update("Product", "Product details", BigDecimal.valueOf(12.50), 3, null,
            "https://storage.example/current.png");
        verify(products).flush();
        assertEquals(groupId, result.groupBuy().id());
    }

    @Test
    void ownerCanReplaceImagesWithoutCreatingAnotherGroup() {
        UUID coverId = UUID.randomUUID();
        UUID productImageId = UUID.randomUUID();
        UpdateRequest request = new UpdateRequest("Updated title", "Updated details", GroupBuyType.ORDER,
            Instant.parse("2099-01-01T00:00:00Z"), Instant.parse("2099-02-01T00:00:00Z"),
            List.of(new UpdateProductRequest(productId, "Product", "Product details", BigDecimal.TEN, 2,
                null, productImageId, false)), coverId, false);
        when(images.attach(coverId, ownerId, groupId)).thenReturn("https://storage.example/cover.png");
        when(images.attach(productImageId, ownerId, groupId)).thenReturn("https://storage.example/product.png");

        service.update(groupId, request, authentication);

        verify(images).attach(coverId, ownerId, groupId);
        verify(images).attach(productImageId, ownerId, groupId);
        verify(group).update("Updated title", "Updated details", request.recruitmentStartsAt(),
            request.recruitmentEndsAt(), "https://storage.example/cover.png");
        verify(product).update("Product", "Product details", BigDecimal.TEN, 2, null,
            "https://storage.example/product.png");
        verify(groups, never()).save(any(GroupBuy.class));
    }

    @Test
    void ownerCanDeleteWithoutOrdersAndDeletionIsSoft() {
        service.delete(groupId, authentication);

        verify(group).softDelete(any(Instant.class));
        verify(orders).existsByGroupBuy_Id(groupId);
        verify(groups, never()).delete(any(GroupBuy.class));
    }

    @Test
    void repeatedDeleteDoesNotRepeatMutation() {
        when(groups.lockActiveById(groupId)).thenReturn(Optional.of(group), Optional.empty());

        service.delete(groupId, authentication);
        ResponseStatusException secondRequest = assertThrows(ResponseStatusException.class,
            () -> service.delete(groupId, authentication));

        assertEquals(HttpStatus.NOT_FOUND, secondRequest.getStatusCode());
        verify(group, times(1)).softDelete(any(Instant.class));
    }

    @Test
    void anotherMemberCannotUpdateOrDelete() {
        User anotherLeader = mock(User.class);
        when(anotherLeader.getId()).thenReturn(UUID.randomUUID());
        when(group.getLeader()).thenReturn(anotherLeader);

        assertThrows(AccessDeniedException.class, () -> service.update(groupId, request(productId, BigDecimal.TEN, 2), authentication));
        assertThrows(AccessDeniedException.class, () -> service.delete(groupId, authentication));
        verifyNoInteractions(orders, products);
        verify(group, never()).softDelete(any());
    }

    @Test
    void unauthenticatedMemberCannotReachManagementOperations() {
        when(users.requireConfigured(null)).thenThrow(new AccessDeniedException("Login required"));

        assertThrows(AccessDeniedException.class, () -> service.delete(groupId, null));
        assertThrows(AccessDeniedException.class, () -> service.update(groupId, request(productId, BigDecimal.TEN, 2), null));
        verifyNoInteractions(groups, orders, products);
    }

    @Test
    void anyExistingOrderBlocksUpdateAndDelete() {
        when(orders.existsByGroupBuy_Id(groupId)).thenReturn(true);

        ResponseStatusException updateError = assertThrows(ResponseStatusException.class,
            () -> service.update(groupId, request(productId, BigDecimal.TEN, 2), authentication));
        ResponseStatusException deleteError = assertThrows(ResponseStatusException.class,
            () -> service.delete(groupId, authentication));

        assertEquals(HttpStatus.CONFLICT, updateError.getStatusCode());
        assertEquals(HttpStatus.CONFLICT, deleteError.getStatusCode());
        verify(group, never()).update(any(), any(), any(), any(), any());
        verify(group, never()).softDelete(any());
        verify(products, never()).saveAll(anyList());
    }

    @Test
    void invalidPriceQuantityAndDatesAreRejectedBeforeMutation() {
        UpdateRequest invalidQuantity = request(productId, BigDecimal.TEN, 0);
        UpdateRequest invalidPrice = request(productId, new BigDecimal("-1.00"), 2);
        UpdateRequest invalidDate = new UpdateRequest("Updated title", "Updated details", GroupBuyType.ORDER,
            Instant.parse("2099-01-01T00:00:00Z"), Instant.parse("2098-01-01T00:00:00Z"),
            invalidQuantity.products(), null, false);

        for (UpdateRequest request : List.of(invalidQuantity, invalidPrice, invalidDate)) {
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.update(groupId, request, authentication));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        }
        verify(group, never()).update(any(), any(), any(), any(), any());
    }

    private static UpdateRequest request(UUID productId, BigDecimal price, int quantity) {
        return new UpdateRequest("Updated title", "Updated details", GroupBuyType.ORDER,
            Instant.parse("2099-01-01T00:00:00Z"), Instant.parse("2099-02-01T00:00:00Z"),
            List.of(new UpdateProductRequest(productId, "Product", "Product details", price, quantity,
                null, null, false)), null, false);
    }
}
