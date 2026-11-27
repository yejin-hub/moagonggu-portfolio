package com.moagonggu.backend.groupbuy;

import com.moagonggu.backend.domain.GroupBuy;
import com.moagonggu.backend.domain.GroupBuyOrder;
import com.moagonggu.backend.domain.Product;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.GroupBuyStatus;
import com.moagonggu.backend.domain.enums.GroupBuyType;
import com.moagonggu.backend.domain.enums.GroupBuyProgressStatus;
import com.moagonggu.backend.domain.enums.OrderStatus;
import com.moagonggu.backend.domain.enums.PurchaseType;
import com.moagonggu.backend.repository.GroupBuyOrderRepository;
import com.moagonggu.backend.repository.GroupBuyFavoriteRepository;
import com.moagonggu.backend.repository.GroupBuyRepository;
import com.moagonggu.backend.repository.ProductRepository;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.repository.CategoryRepository;
import com.moagonggu.backend.storage.ImageService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static com.moagonggu.backend.groupbuy.GroupBuyDtos.*;

@Service
@Transactional(readOnly = true)
public class GroupBuyService {
    private final GroupBuyRepository groups;
    private final GroupBuyOrderRepository orders;
    private final ProductRepository products;
    private final CurrentUserResolver users;
    private final UserRepository members;
    private final ImageService images;
    private final CategoryRepository categories;
    private final RecruitmentState recruitment;
    private final GroupBuyFavoriteRepository favorites;

    public GroupBuyService(GroupBuyRepository groups, GroupBuyOrderRepository orders, ProductRepository products,
        CurrentUserResolver users, UserRepository members, ImageService images, CategoryRepository categories) {
        this(groups, orders, products, users, members, images, categories,
            new RecruitmentState(products, orders, null, null), null);
    }

    public GroupBuyService(
        GroupBuyRepository groups,
        GroupBuyOrderRepository orders,
        ProductRepository products,
        CurrentUserResolver users,
        UserRepository members,
        ImageService images, CategoryRepository categories, RecruitmentState recruitment
    ) {
        this(groups, orders, products, users, members, images, categories, recruitment, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GroupBuyService(
        GroupBuyRepository groups, GroupBuyOrderRepository orders, ProductRepository products,
        CurrentUserResolver users, UserRepository members, ImageService images,
        CategoryRepository categories, RecruitmentState recruitment, GroupBuyFavoriteRepository favorites
    ) {
        this.groups = groups;
        this.orders = orders;
        this.products = products;
        this.users = users;
        this.members = members;
        this.images = images;
        this.categories = categories;
        this.recruitment = recruitment;
        this.favorites = favorites;
    }

    @Transactional
    public Detail create(CreateRequest request, Authentication authentication) {
        User identity = users.requireConfigured(authentication);
        User leader = members.lockById(identity.getId())
            .orElseThrow(() -> new AccessDeniedException("Account unavailable"));
        boolean hasBank = validateBank(request);
        String purchaseCountry = validatePurchaseOrigin(request.purchaseType(), request.purchaseCountry());
        UUID key = request.submissionKey() == null ? UUID.randomUUID() : request.submissionKey();
        // Preserve submission hashes for requests sent before purchase and bank fields existed.
        String requestText = request.toString();
        String beforePurchase = requestText.substring(0, requestText.lastIndexOf(", purchaseType=")) + "]";
        String previousText = beforePurchase.substring(0, beforePurchase.lastIndexOf(", bankName=")) + "]";
        String hash = com.moagonggu.backend.auth.EmailAccountService.hash(request.purchaseType()!=null
            ? requestText : hasBank ? beforePurchase : previousText);
        // Keep retries created before the optional category field was introduced compatible.
        String legacyHash=request.purchaseType()==null && !hasBank && request.categoryId()==null
            ? com.moagonggu.backend.auth.EmailAccountService.hash(previousText.substring(0,previousText.lastIndexOf(", categoryId="))+"]")
            : null;
        var previous = groups.findByLeader_IdAndSubmissionKey(leader.getId(), key);
        if (previous.isPresent()) {
            if (previous.get().getDeletedAt() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Submission key belongs to a deleted group buy");
            }
            if (!hash.equals(previous.get().getSubmissionHash()) && (legacyHash==null || !legacyHash.equals(previous.get().getSubmissionHash()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Submission key already used for different content");
            }
            return detail(previous.get().getId());
        }
        validateRules(request);
        String categoryId=validateCategory(request.categoryId());
        GroupBuy group = groups.save(new GroupBuy(
            request.title().strip(), request.description(), leader, GroupBuyStatus.RECRUITING,
            request.recruitmentStartsAt(), request.recruitmentEndsAt(), request.type()
        ));
        group.setCategoryId(categoryId);
        group.setPurchaseOrigin(request.purchaseType(), purchaseCountry);
        if (hasBank) group.configureBank(request.bankName().strip(), request.accountNumber().strip(), request.accountHolder().strip(), 24);
        group.setSubmission(key, hash, images.attach(request.coverImageId(), leader.getId(), group.getId()));
        List<Product> saved = products.saveAll(request.products().stream().map(item -> {
            Product product = new Product(
                group, item.name().strip(), item.description(), item.unitPrice(), item.stockQuantity(),
                item.slotCode() == null ? null : item.slotCode().strip()
            );
            product.setImageUrl(images.attach(item.imageId(), leader.getId(), group.getId()));
            return product;
        }).toList());
        return new Detail(group.getLeader().getId(), Summary.from(group), saved.stream().map(ProductResponse::from).toList());
    }

    private static boolean validateBank(CreateRequest request) {
        String name = request.bankName(), number = request.accountNumber(), holder = request.accountHolder();
        if (name == null && number == null && holder == null) return false;
        if (name == null || name.isBlank() || name.length() > 80
            || number == null || !number.matches("[0-9 -]{6,64}") || number.replaceAll("[^0-9]", "").length() < 6
            || holder == null || holder.isBlank() || holder.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid bank account");
        }
        return true;
    }

    private static String validatePurchaseOrigin(PurchaseType type, String country) {
        if (country!=null && country.length()>100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid purchase country");
        if (type==null) {
            if (country!=null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Purchase type is required with country");
            return null;
        }
        if (type==PurchaseType.DOMESTIC) return null;
        if (country==null || country.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Purchase country is required for overseas purchases");
        return country.strip();
    }

    static void validateRules(CreateRequest request) {
        if (request.type() != GroupBuyType.ORDER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "New group buys must use ORDER type");
        }
        if (!request.recruitmentEndsAt().isAfter(Instant.now())
            || !request.recruitmentEndsAt().isAfter(request.recruitmentStartsAt())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Recruitment end must be in the future and after start"
            );
        }
        for (ProductRequest product : request.products()) {
            if (product.slotCode() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ORDER must not have slot codes");
            }
        }
    }

    @Transactional
    public Detail update(UUID id, UpdateRequest request, Authentication authentication) {
        User identity = users.requireConfigured(authentication);
        GroupBuy group = lockOwnedActiveGroup(id, identity.getId());
        List<Product> existing = products.lockByGroupBuyIdOrderById(id);
        validateUpdateRules(group, request);
        String purchaseCountry=validatePurchaseOrigin(request.purchaseType(), request.purchaseCountry());
        String categoryId=request.categoryId()==null ? group.getCategoryId() : validateCategory(request.categoryId());
        if (orders.existsByGroupBuy_Id(id) || existing.stream().anyMatch(product -> product.getReservedQuantity()>0)) {
            return updateWithOrders(group, existing, request, categoryId, purchaseCountry);
        }
        Map<UUID, Product> existingById = new HashMap<>();
        existing.forEach(product -> existingById.put(product.getId(), product));
        Set<UUID> retainedIds = new HashSet<>();
        String coverImage = request.coverImageId() != null
            ? images.attach(request.coverImageId(), identity.getId(), id)
            : Boolean.TRUE.equals(request.removeCoverImage()) ? null : group.getCoverImageUrl();
        List<Product> updated = new ArrayList<>(request.products().size());
        for (UpdateProductRequest item : request.products()) {
            Product previous = null;
            if (item.id() != null) {
                if (!retainedIds.add(item.id()) || (previous = existingById.get(item.id())) == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product does not belong to this group buy");
                }
            }
            if (item.imageId() != null && Boolean.TRUE.equals(item.removeImage())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose either a new image or image removal");
            }
            String imageUrl = item.imageId() != null
                ? images.attach(item.imageId(), identity.getId(), id)
                : Boolean.TRUE.equals(item.removeImage()) ? null : previous == null ? null : previous.getImageUrl();
            Product product = previous == null
                ? new Product(group, item.name().strip(), item.description(), item.unitPrice(),
                    item.stockQuantity(), normalizeSlot(item.slotCode()))
                : previous;
            product.update(item.name().strip(), item.description(), item.unitPrice(), item.stockQuantity(),
                normalizeSlot(item.slotCode()), imageUrl);
            updated.add(product);
        }
        group.update(request.title().strip(), request.description(), request.recruitmentStartsAt(),
            request.recruitmentEndsAt(), coverImage);
        List<Product> removed = existing.stream()
            .filter(product -> !retainedIds.contains(product.getId()))
            .toList();
        products.deleteAll(removed);
        products.flush();
        products.saveAll(updated);
        group.setCategoryId(categoryId);
        if (request.purchaseType()!=null) group.setPurchaseOrigin(request.purchaseType(), purchaseCountry);
        return new Detail(group.getLeader().getId(), Summary.from(group), updated.stream().map(ProductResponse::from).toList());
    }

    @Transactional
    public void delete(UUID id, Authentication authentication) {
        User identity = users.requireConfigured(authentication);
        GroupBuy group = lockOwnedActiveGroup(id, identity.getId());
        ensureNoOrdersOrReservations(id);
        group.softDelete(Instant.now());
    }

    private GroupBuy lockOwnedActiveGroup(UUID id, UUID ownerId) {
        GroupBuy group = groups.lockActiveById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group buy not found"));
        if (!group.getLeader().getId().equals(ownerId)) {
            throw new AccessDeniedException("Only the group leader can manage this group buy");
        }
        return group;
    }

    private List<Product> ensureNoOrdersOrReservations(UUID groupBuyId) {
        if (orders.existsByGroupBuy_Id(groupBuyId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Group buys with orders cannot be changed or deleted");
        }
        List<Product> currentProducts = products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(groupBuyId);
        if (currentProducts.stream().anyMatch(product -> product.getReservedQuantity() > 0)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Group buys with reserved inventory cannot be changed or deleted"
            );
        }
        return currentProducts;
    }

    public record EditPolicy(boolean inventoryOnly, boolean canExtendRecruitment) {}
    public EditPolicy editPolicy(UUID id, Authentication authentication) {
        User user=users.requireConfigured(authentication);
        GroupBuy group=groups.findByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!group.getLeader().getId().equals(user.getId())) throw new AccessDeniedException("Only the group leader can manage this group buy");
        boolean restricted=orders.existsByGroupBuy_Id(id) || products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(id).stream()
            .anyMatch(product -> product.getReservedQuantity()>0);
        return new EditPolicy(restricted, group.getStatus()==GroupBuyStatus.RECRUITING);
    }

    private Detail updateWithOrders(GroupBuy group, List<Product> existing, UpdateRequest request,String categoryId,String purchaseCountry) {
        // Never update a referenced product's metadata or replace/delete its row.
        if (!group.getTitle().equals(request.title().strip()) || !sameText(group.getDescription(),request.description())
            || request.coverImageId()!=null || Boolean.TRUE.equals(request.removeCoverImage())
            || request.products().size()!=existing.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"주문이 있는 공구는 총재고 증가와 모집 종료 연장만 가능합니다.");
        }
        Map<UUID,Product> byId=new HashMap<>();
        existing.forEach(product -> byId.put(product.getId(),product));
        Set<UUID> seen=new HashSet<>();
        for (UpdateProductRequest item:request.products()) {
            Product product=byId.get(item.id());
            if (product==null || !seen.add(item.id()) || !product.getName().equals(item.name().strip())
                || !sameText(product.getDescription(),item.description()) || product.getUnitPrice().compareTo(item.unitPrice())!=0
                || !java.util.Objects.equals(normalizeSlot(product.getSlotCode()),normalizeSlot(item.slotCode()))
                || item.imageId()!=null || Boolean.TRUE.equals(item.removeImage())
                || item.stockQuantity()<product.getStockQuantity() || item.stockQuantity()<product.getReservedQuantity()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,"기존 상품은 총재고만 늘릴 수 있습니다. 가격·상품명·이미지·구성 변경은 불가합니다.");
            }
        }
        // Validate the entire request before mutating any product.
        for (UpdateProductRequest item:request.products()) byId.get(item.id()).increaseStockTo(item.stockQuantity());
        group.update(group.getTitle(),group.getDescription(),group.getRecruitmentStartsAt(),request.recruitmentEndsAt(),group.getCoverImageUrl());
        group.setCategoryId(categoryId);
        if (request.purchaseType()!=null) group.setPurchaseOrigin(request.purchaseType(), purchaseCountry);
        return new Detail(group.getLeader().getId(),Summary.from(group),existing.stream().map(ProductResponse::from).toList());
    }

    private static boolean sameText(String first,String second) {
        return java.util.Objects.equals(first==null ? "" : first,second==null ? "" : second);
    }

    private static String normalizeSlot(String slotCode) {
        return slotCode == null || slotCode.isBlank() ? null : slotCode.strip();
    }

    private static void validateUpdateRules(GroupBuy group, UpdateRequest request) {
        if (group.getStatus()!=GroupBuyStatus.RECRUITING && group.getStatus()!=GroupBuyStatus.FULL)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"종료·취소된 공구는 수정하거나 재개할 수 없습니다.");
        if (group.getType() != request.type()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A group buy's type cannot be changed");
        }
        if (!request.recruitmentStartsAt().equals(group.getRecruitmentStartsAt()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"기존 모집 시작 시각은 변경할 수 없습니다.");
        boolean extending=!request.recruitmentEndsAt().equals(group.getRecruitmentEndsAt());
        if (!request.recruitmentEndsAt().isAfter(request.recruitmentStartsAt())
            || (extending && (group.getStatus()!=GroupBuyStatus.RECRUITING
                || !request.recruitmentEndsAt().isAfter(Instant.now())
                || !request.recruitmentEndsAt().isAfter(group.getRecruitmentEndsAt())))) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Recruitment end can only be extended into the future for recruiting groups"
            );
        }
        Set<String> slotCodes = new HashSet<>();
        for (UpdateProductRequest product : request.products()) {
            BigDecimal price = product.unitPrice();
            if (price == null || product.stockQuantity() == null || price.signum() < 0
                || price.precision() - price.scale() > 10 || price.scale() > 2 || product.stockQuantity() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid product price or quantity");
            }
            String slotCode = normalizeSlot(product.slotCode());
            if (request.type() == GroupBuyType.ORDER && slotCode != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ORDER products must not have slot codes");
            }
            if (request.type() == GroupBuyType.SLOT && slotCode != null) {
                if (product.stockQuantity() != 1) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SLOT products with a slot code must have quantity 1");
                }
                if (!slotCodes.add(slotCode)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SLOT codes must be unique within a group buy");
                }
            }
        }
        if (request.coverImageId() != null && Boolean.TRUE.equals(request.removeCoverImage())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose either a new cover image or image removal");
        }
    }

    public List<CategoryResponse> categories() {
        return categories.findAllByOrderBySortOrderAscIdAsc().stream().map(CategoryResponse::from).toList();
    }
    private String validateCategory(String id) {
        if (id==null || id.isBlank()) return null;
        var category=categories.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown category"));
        Set<String> visited=new HashSet<>();
        int depth=0;
        while (category!=null) {
            if (!visited.add(category.getId()) || ++depth>3)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid category hierarchy");
            String parentId=category.getParentId();
            category=parentId==null ? null : categories.findById(parentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid category hierarchy"));
        }
        return id;
    }

    private List<String> categoryAndDescendantIds(String selected) {
        List<String> ids=new ArrayList<>();
        Set<String> visited=new HashSet<>();
        var queue=new ArrayDeque<String>();
        visited.add(selected);
        queue.add(selected);
        while (!queue.isEmpty()) {
            for (var child:categories.findByParentId(queue.remove())) {
                if (visited.add(child.getId())) {
                    ids.add(child.getId());
                    queue.add(child.getId());
                }
            }
        }
        ids.add(selected);
        return ids;
    }
    public PageResponse list(int page,int size,GroupBuyStatus status,GroupBuyType type,String q) {
        return list(page,size,status,type,q,null);
    }
    public PageResponse list(int page, int size, GroupBuyStatus status, GroupBuyType type, String q,String categoryId) {
        return list(page, size, status, type, q, categoryId, null);
    }
    public PageResponse list(int page, int size, GroupBuyStatus status, GroupBuyType type, String q, String categoryId,
            GroupBuyProgressStatus progressStatus) {
        return list(page, size, status, type, q, categoryId, progressStatus, "latest");
    }
    public PageResponse list(int page, int size, GroupBuyStatus status, GroupBuyType type, String q, String categoryId,
            GroupBuyProgressStatus progressStatus, String sort) {
        if (!"latest".equals(sort) && !"popular".equals(sort))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sort must be latest or popular");
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page >= 0 and 1 <= size <= 100 required");
        }
        if (q.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search is limited to 200 characters");
        }
        if ("popular".equals(sort) && progressStatus == null)
            return popularSqlList(page, size, status, type, q, categoryId);
        Specification<GroupBuy> filter = searchFilter(status, type, q, categoryId);
        if ("popular".equals(sort)) return popularList(page, size, filter, progressStatus);
        if (progressStatus != null) {
            List<Summary> matching = groups.findAll(filter,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))).stream()
                .map(group -> summary(group, recruitment.inspect(group)))
                .filter(group -> group.progressStatus() == progressStatus)
                .toList();
            long offset = (long) page * size;
            List<Summary> content = offset >= matching.size() ? List.of()
                : matching.subList((int) offset, (int) Math.min(offset + size, matching.size()));
            return new PageResponse(content, page, size, matching.size(),
                (int) Math.ceil((double) matching.size() / size));
        }
        Page<GroupBuy> result = groups.findAll(filter, PageRequest.of(page, size,
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new PageResponse(result.getContent().stream().map(this::summary).toList(),
            page, size, result.getTotalElements(), result.getTotalPages());
    }

    private PageResponse popularSqlList(int page, int size, GroupBuyStatus status, GroupBuyType type,
            String q, String categoryId) {
        String keyword = normalizedSearch(q);
        String pattern = "%" + keyword.replace("\\", "\\\\").replace("%", "\\%")
            .replace("_", "\\_") + "%";
        String selectedCategory = validateCategory(categoryId);
        Instant now = Instant.now();
        Page<UUID> ids = groups.findPopularIds(status == null ? null : status.name(),
            type == null ? null : type.name(), pattern, keyword.isBlank(), selectedCategory,
            now.minus(Duration.ofDays(7)), now, PageRequest.of(page, size));
        Map<UUID, GroupBuy> byId = new HashMap<>();
        groups.findAllById(ids.getContent()).forEach(group -> byId.put(group.getId(), group));
        List<Summary> content = ids.getContent().stream().map(byId::get).map(this::summary).toList();
        return new PageResponse(content, page, size, ids.getTotalElements(), ids.getTotalPages());
    }

    private PageResponse popularList(int page, int size, Specification<GroupBuy> filter,
            GroupBuyProgressStatus progressStatus) {
        List<GroupBuy> candidates = groups.findAll(filter,
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Map<UUID, RecruitmentState.Snapshot> snapshots = new HashMap<>();
        if (progressStatus != null) candidates = candidates.stream().filter(group -> {
            var snapshot = recruitment.inspect(group);
            snapshots.put(group.getId(), snapshot);
            return snapshot.progress() == progressStatus;
        }).toList();
        Map<UUID, Long> scores = new HashMap<>();
        Instant now = Instant.now();
        Instant since = now.minus(Duration.ofDays(7));
        // Aggregate in bounded groups. Summaries are built only for the selected page.
        for (int start = 0; start < candidates.size(); start += 500) {
            List<UUID> ids = candidates.subList(start, Math.min(start + 500, candidates.size()))
                .stream().map(GroupBuy::getId).toList();
            for (var count : favorites.countByGroupIds(ids))
                scores.merge(count.getGroupId(), count.getTotal(), Long::sum);
            for (var count : orders.countValidRecentByGroupIds(ids, since, now))
                scores.merge(count.getGroupId(), 3L * count.getTotal(), Long::sum);
        }
        candidates = candidates.stream().sorted(Comparator
            .comparingLong((GroupBuy group) -> scores.getOrDefault(group.getId(), 0L)).reversed()
            .thenComparing(GroupBuy::getCreatedAt, Comparator.reverseOrder())
            .thenComparing(GroupBuy::getId, Comparator.reverseOrder())).toList();
        long offset = (long) page * size;
        List<Summary> content = offset >= candidates.size() ? List.of()
            : candidates.subList((int) offset, (int) Math.min(offset + size, candidates.size())).stream()
                .map(group -> snapshots.containsKey(group.getId())
                    ? summary(group, snapshots.get(group.getId())) : summary(group)).toList();
        return new PageResponse(content, page, size, candidates.size(),
            (int) Math.ceil((double) candidates.size() / size));
    }

    public List<SearchSuggestion> autocomplete(String q, GroupBuyStatus status, String categoryId) {
        return autocomplete(q, status, null, categoryId);
    }

    public List<SearchSuggestion> autocomplete(String q, GroupBuyStatus status,
            GroupBuyProgressStatus progressStatus, String categoryId) {
        String keyword = normalizedSearch(q);
        if (keyword.isBlank()) return List.of();
        if (keyword.length() > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search is limited to 200 characters");
        List<GroupBuy> candidates = progressStatus == null
            ? groups.findAll(searchFilter(status, null, keyword, categoryId),
                PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt")))).getContent()
            : groups.findAll(searchFilter(status, null, keyword, categoryId),
                Sort.by(Sort.Order.desc("createdAt"))).stream()
                .filter(group -> recruitment.inspect(group).progress() == progressStatus)
                .toList();
        return candidates.stream()
            .sorted(java.util.Comparator.comparing((GroupBuy group) ->
                !group.getTitle().toLowerCase(Locale.ROOT).startsWith(keyword)))
            .limit(8).map(group -> new SearchSuggestion(group.getId(), group.getTitle())).toList();
    }

    public List<SearchSuggestion> similar(String q, GroupBuyStatus status, String categoryId) {
        return similar(q, status, null, categoryId);
    }

    public List<SearchSuggestion> similar(String q, GroupBuyStatus status,
            GroupBuyProgressStatus progressStatus, String categoryId) {
        String keyword = normalizedSearch(q);
        if (keyword.length() < 2) return List.of();
        if (keyword.length() > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search is limited to 200 characters");
        List<GroupBuy> candidates = progressStatus == null
            ? groups.findAll(searchFilter(status, null, "", categoryId),
                PageRequest.of(0, 200, Sort.by(Sort.Order.desc("createdAt")))).getContent()
            : groups.findAll(searchFilter(status, null, "", categoryId),
                Sort.by(Sort.Order.desc("createdAt"))).stream()
                .filter(group -> recruitment.inspect(group).progress() == progressStatus)
                .toList();
        return candidates.stream()
            .filter(group -> !group.getTitle().toLowerCase(Locale.ROOT).contains(keyword))
            .map(group -> new ScoredSuggestion(group, similarity(keyword, group.getTitle().toLowerCase(Locale.ROOT))))
            .filter(value -> value.score() >= 0.58)
            .sorted(java.util.Comparator.comparingDouble(ScoredSuggestion::score).reversed()
                .thenComparing(value -> value.group().getCreatedAt(), java.util.Comparator.reverseOrder()))
            .limit(5).map(value -> new SearchSuggestion(value.group().getId(), value.group().getTitle())).toList();
    }

    private Specification<GroupBuy> searchFilter(GroupBuyStatus status, GroupBuyType type, String q, String categoryId) {
        String keyword = normalizedSearch(q);
        String pattern = "%" + keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String selected = validateCategory(categoryId);
        List<String> categoryIds = selected == null ? null : categoryAndDescendantIds(selected);
        Instant now = Instant.now();
        return (root, query, cb) -> cb.and(
            cb.isNull(root.get("deletedAt")),
            cb.notEqual(root.get("status"), GroupBuyStatus.CANCELLED),
            categoryIds == null ? cb.conjunction() : root.get("categoryId").in(categoryIds),
            publicStatusPredicate(status, now, root, query, cb),
            type == null ? cb.conjunction() : cb.equal(root.get("type"), type),
            keyword.isBlank() ? cb.conjunction() : cb.like(cb.lower(root.get("title")), pattern, '\\')
        );
    }

    private static String normalizedSearch(String value) {
        return value == null ? "" : value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static double similarity(String query, String title) {
        double best = similarityPair(query, title);
        for (String token : title.split("\\s+")) best = Math.max(best, similarityPair(query, token));
        if (title.length() >= query.length()) {
            for (int index = 0; index <= title.length() - query.length(); index++)
                best = Math.max(best, similarityPair(query, title.substring(index, index + query.length())));
        }
        return best;
    }

    private static double similarityPair(String left, String right) {
        int[] previous = new int[right.length() + 1];
        for (int column = 0; column <= right.length(); column++) previous[column] = column;
        for (int row = 1; row <= left.length(); row++) {
            int[] current = new int[right.length() + 1]; current[0] = row;
            for (int column = 1; column <= right.length(); column++) {
                int cost = left.charAt(row - 1) == right.charAt(column - 1) ? 0 : 1;
                current[column] = Math.min(Math.min(current[column - 1] + 1, previous[column] + 1), previous[column - 1] + cost);
            }
            previous = current;
        }
        return 1.0 - (double) previous[right.length()] / Math.max(left.length(), right.length());
    }

    private record ScoredSuggestion(GroupBuy group, double score) {}

    private Predicate publicStatusPredicate(GroupBuyStatus status, Instant now, Root<GroupBuy> root,
        jakarta.persistence.criteria.CriteriaQuery<?> query, jakarta.persistence.criteria.CriteriaBuilder cb) {
        if (status == null) return cb.conjunction();
        if (status != GroupBuyStatus.RECRUITING && status != GroupBuyStatus.CLOSED) {
            return cb.equal(root.get("status"), status);
        }
        if (query == null) return cb.equal(root.get("status"), status);
        Predicate recruiting = cb.and(
            cb.equal(root.get("status"), GroupBuyStatus.RECRUITING),
            cb.lessThanOrEqualTo(root.get("recruitmentStartsAt"), now),
            cb.greaterThan(root.get("recruitmentEndsAt"), now),
            cb.not(root.get("id").in(groups.findFullyConfirmedIds()))
        );
        if (status == GroupBuyStatus.RECRUITING) return recruiting;
        return cb.or(
            root.get("status").in(GroupBuyStatus.FULL, GroupBuyStatus.CLOSED),
            cb.and(
                cb.equal(root.get("status"), GroupBuyStatus.RECRUITING),
                cb.lessThanOrEqualTo(root.get("recruitmentStartsAt"), now),
                cb.lessThanOrEqualTo(root.get("recruitmentEndsAt"), now)
            )
        );
    }

    public Detail detail(UUID id) {
        GroupBuy group = groups.findByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Group buy not found"));
        var snapshot = recruitment.inspect(group);
        return new Detail(group.getLeader().getId(), summary(group, snapshot), products.findByGroupBuyIdOrderByCreatedAtAscIdAsc(id)
            .stream().map(product -> ProductResponse.from(product, snapshot.products().get(product.getId()))).toList());
    }

    public List<MySummary> createdByCurrentUser(Authentication authentication) {
        User user = users.requireUser(authentication);
        return groups.findByLeader_IdAndDeletedAtIsNullOrderByCreatedAtDesc(user.getId()).stream()
            .map(group -> new MySummary(group.getId(),group.getTitle(),group.getDescription(),group.getType(),group.getStatus(),recruitment.inspect(group).progress(),group.getRecruitmentEndsAt(),group.getCoverImageUrl(),products.countByGroupBuy_Id(group.getId()),orders.countByGroupBuy_Id(group.getId()),orders.countByGroupBuy_IdAndStatus(group.getId(),OrderStatus.PENDING),group.getPurchaseType(),group.getPurchaseCountry()))
            .toList();
    }

    public List<MySummary> participatedByCurrentUser(Authentication authentication) {
        User user = users.requireUser(authentication);
        return orders.findByParticipant_IdAndStatusNotAndGroupBuy_DeletedAtIsNullOrderByCreatedAtDesc(
                user.getId(), OrderStatus.CANCELLED
            ).stream()
            .map(GroupBuyOrder::getGroupBuy)
            .map(group -> MySummary.from(group, products.countByGroupBuy_Id(group.getId()), recruitment.inspect(group).progress()))
            .toList();
    }

    Summary summary(GroupBuy group) {
        return summary(group, recruitment.inspect(group));
    }

    private Summary summary(GroupBuy group, RecruitmentState.Snapshot snapshot) {
        int available = snapshot.available();
        return new Summary(group.getId(), group.getTitle(), group.getDescription(), group.getType(), group.getStatus(),
            snapshot.progress(), available, group.getRecruitmentStartsAt(), group.getRecruitmentEndsAt(),
            group.getCreatedAt(), group.getCoverImageUrl(), group.getCategoryId(), group.getPurchaseType(), group.getPurchaseCountry());
    }
}
