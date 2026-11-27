package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public final class GroupBuyDtos {
    private GroupBuyDtos() {}
    public record CreateRequest(@NotBlank @Size(max=200) String title, String description,
        @NotNull GroupBuyType type, @NotNull Instant recruitmentStartsAt,
        @NotNull Instant recruitmentEndsAt,
        @NotEmpty @Size(max=100) List<@NotNull @Valid ProductRequest> products, UUID coverImageId, UUID submissionKey,
        @Size(max=80) String categoryId, String bankName, String accountNumber, String accountHolder,
        PurchaseType purchaseType, @Size(max=100) String purchaseCountry) {
        public CreateRequest(String title,String description,GroupBuyType type,Instant recruitmentStartsAt,Instant recruitmentEndsAt,List<ProductRequest> products,UUID coverImageId,UUID submissionKey) {
            this(title,description,type,recruitmentStartsAt,recruitmentEndsAt,products,coverImageId,submissionKey,null,null,null,null,null,null);
        }
        public CreateRequest(String title,String description,GroupBuyType type,Instant recruitmentStartsAt,Instant recruitmentEndsAt,List<ProductRequest> products,UUID coverImageId,UUID submissionKey,String categoryId) {
            this(title,description,type,recruitmentStartsAt,recruitmentEndsAt,products,coverImageId,submissionKey,categoryId,null,null,null,null,null);
        }
        public CreateRequest(String title,String description,GroupBuyType type,Instant recruitmentStartsAt,Instant recruitmentEndsAt,List<ProductRequest> products,UUID coverImageId,UUID submissionKey,String categoryId,String bankName,String accountNumber,String accountHolder) {
            this(title,description,type,recruitmentStartsAt,recruitmentEndsAt,products,coverImageId,submissionKey,categoryId,bankName,accountNumber,accountHolder,null,null);
        }
    }
    public record UpdateRequest(@NotBlank @Size(max=200) String title, @Size(max=10000) String description,
        @NotNull GroupBuyType type, @NotNull Instant recruitmentStartsAt, @NotNull Instant recruitmentEndsAt,
        @NotEmpty @Size(max=100) List<@NotNull @Valid UpdateProductRequest> products, UUID coverImageId,
        Boolean removeCoverImage, @Size(max=80) String categoryId,
        PurchaseType purchaseType, @Size(max=100) String purchaseCountry) {
        public UpdateRequest(String title,String description,GroupBuyType type,Instant recruitmentStartsAt,Instant recruitmentEndsAt,List<UpdateProductRequest> products,UUID coverImageId,Boolean removeCoverImage) {
            this(title,description,type,recruitmentStartsAt,recruitmentEndsAt,products,coverImageId,removeCoverImage,null,null,null);
        }
        public UpdateRequest(String title,String description,GroupBuyType type,Instant recruitmentStartsAt,Instant recruitmentEndsAt,List<UpdateProductRequest> products,UUID coverImageId,Boolean removeCoverImage,String categoryId) {
            this(title,description,type,recruitmentStartsAt,recruitmentEndsAt,products,coverImageId,removeCoverImage,categoryId,null,null);
        }
    }
    public record UpdateProductRequest(UUID id, @NotBlank @Size(max=200) String name, @Size(max=10000) String description,
        @NotNull @DecimalMin("0.00") @Digits(integer=10, fraction=2) BigDecimal unitPrice,
        @NotNull @Min(1) Integer stockQuantity, @Size(max=80) String slotCode, UUID imageId, Boolean removeImage) {}
    public record ProductRequest(@NotBlank @Size(max=200) String name, String description,
        @NotNull @DecimalMin("0.00") @Digits(integer=10, fraction=2) BigDecimal unitPrice,
        @NotNull @Min(1) Integer stockQuantity, @Size(max=80) String slotCode, UUID imageId) {}
    public record Summary(UUID id, String title, String description, GroupBuyType type,
        GroupBuyStatus status, GroupBuyProgressStatus progressStatus, int availableQuantity,
        Instant recruitmentStartsAt, Instant recruitmentEndsAt, Instant createdAt, String coverImageUrl, String categoryId,
        PurchaseType purchaseType, String purchaseCountry) {
        public Summary(UUID id,String title,String description,GroupBuyType type,GroupBuyStatus status,Instant recruitmentStartsAt,Instant recruitmentEndsAt,Instant createdAt,String coverImageUrl) {
            this(id,title,description,type,status,null,0,recruitmentStartsAt,recruitmentEndsAt,createdAt,coverImageUrl,null,null,null);
        }
        public Summary(UUID id,String title,String description,GroupBuyType type,GroupBuyStatus status,GroupBuyProgressStatus progressStatus,int availableQuantity,Instant recruitmentStartsAt,Instant recruitmentEndsAt,Instant createdAt,String coverImageUrl,String categoryId) {
            this(id,title,description,type,status,progressStatus,availableQuantity,recruitmentStartsAt,recruitmentEndsAt,createdAt,coverImageUrl,categoryId,null,null);
        }
        static Summary from(GroupBuy g) {
            return new Summary(g.getId(),g.getTitle(),g.getDescription(),g.getType(),g.getStatus(),null,0,
                g.getRecruitmentStartsAt(),g.getRecruitmentEndsAt(),g.getCreatedAt(),g.getCoverImageUrl(),g.getCategoryId(),g.getPurchaseType(),g.getPurchaseCountry());
        }
    }
    public record MySummary(UUID id, String title, String description, GroupBuyType type, GroupBuyStatus status, GroupBuyProgressStatus progressStatus,
        Instant recruitmentEndsAt, String coverImageUrl, long productCount, long orderCount, long pendingOrderCount,
        PurchaseType purchaseType, String purchaseCountry) {
        public MySummary(UUID id,String title,String description,GroupBuyType type,GroupBuyStatus status,Instant recruitmentEndsAt,String coverImageUrl,long productCount) {
            this(id,title,description,type,status,null,recruitmentEndsAt,coverImageUrl,productCount,0,0,null,null);
        }
        public MySummary(UUID id,String title,String description,GroupBuyType type,GroupBuyStatus status,GroupBuyProgressStatus progressStatus,Instant recruitmentEndsAt,String coverImageUrl,long productCount,long orderCount,long pendingOrderCount) {
            this(id,title,description,type,status,progressStatus,recruitmentEndsAt,coverImageUrl,productCount,orderCount,pendingOrderCount,null,null);
        }
        static MySummary from(GroupBuy groupBuy, long productCount, GroupBuyProgressStatus progress) {
            return new MySummary(groupBuy.getId(),groupBuy.getTitle(),groupBuy.getDescription(),groupBuy.getType(),
                groupBuy.getStatus(),progress,groupBuy.getRecruitmentEndsAt(),
                groupBuy.getCoverImageUrl(),productCount,0,0,groupBuy.getPurchaseType(),groupBuy.getPurchaseCountry());
        }
    }
    public record CategoryResponse(String id,String name,String parentId,int sortOrder) {
        static CategoryResponse from(Category category) {return new CategoryResponse(category.getId(),category.getName(),category.getParentId(),category.getSortOrder());}
    }
    public record ProductResponse(UUID id, String name, String description, BigDecimal unitPrice,
        int stockQuantity, int reservedQuantity, String slotCode, String imageUrl,
        int availableQuantity, int temporaryQuantity, int confirmedQuantity) {
        static ProductResponse from(Product p) {
            return new ProductResponse(p.getId(),p.getName(),p.getDescription(),p.getUnitPrice(),
                p.getStockQuantity(),p.getReservedQuantity(),p.getSlotCode(),p.getImageUrl(),
                p.getAvailableQuantity(),0,0);
        }
        static ProductResponse from(Product p, RecruitmentState.Quantities quantities) {
            return new ProductResponse(p.getId(),p.getName(),p.getDescription(),p.getUnitPrice(),
                p.getStockQuantity(),p.getReservedQuantity(),p.getSlotCode(),p.getImageUrl(),
                quantities.available(),quantities.temporary(),quantities.confirmed());
        }
    }
    public record Detail(UUID leaderId, Summary groupBuy, List<ProductResponse> products) {}
    public record PageResponse(List<Summary> content, int page, int size, long totalElements, int totalPages) {}
    public record SearchSuggestion(UUID id, String title) {}
}
