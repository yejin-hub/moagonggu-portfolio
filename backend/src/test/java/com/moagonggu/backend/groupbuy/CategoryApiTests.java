package com.moagonggu.backend.groupbuy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.auth.*;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.repository.*;
import com.moagonggu.backend.storage.ImageService;
import java.util.*;
import java.time.Instant;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;

@WebMvcTest({CategoryController.class,GroupBuyController.class})
@Import({SecurityConfig.class,GroupBuyService.class,CurrentUserResolver.class,RecruitmentState.class})
class CategoryApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean UserRepository users;
    @MockitoBean GroupBuyRepository groups;
    @MockitoBean ProductRepository products;
    @MockitoBean GroupBuyOrderRepository orders;
    @MockitoBean GroupBuyFavoriteRepository favorites;
    @MockitoBean OrderItemRepository orderItems;
    @MockitoBean ShipmentRepository shipments;
    @MockitoBean GroupBuyLogisticsRepository logistics;
    @MockitoBean ImageService images;
    @MockitoBean CategoryRepository categories;
    @MockitoBean SearchAnalyticsService searchAnalytics;
    UUID userId=UUID.randomUUID();
    Category parent=new Category("manga","만화",null,10),child=new Category("manga-one-piece","원피스","manga",11);
    @BeforeEach void setup(){
        when(categories.findById(parent.getId())).thenReturn(Optional.of(parent));when(categories.findById(child.getId())).thenReturn(Optional.of(child));
        when(categories.findByParentId(parent.getId())).thenReturn(List.of(child));
        when(categories.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(parent,child));
        User user=new User(null,"Host",null,UserStatus.ACTIVE);ReflectionTestUtils.setField(user,"id",userId);user.changeNickname("Host");
        when(users.findById(userId)).thenReturn(Optional.of(user));when(users.lockById(userId)).thenReturn(Optional.of(user));
        when(groups.save(any())).thenAnswer(call->{GroupBuy group=call.getArgument(0);ReflectionTestUtils.setField(group,"id",UUID.randomUUID());return group;});
        when(products.saveAll(anyList())).thenAnswer(call->call.getArgument(0));
        when(groups.findAll(any(org.springframework.data.jpa.domain.Specification.class),any(org.springframework.data.domain.Pageable.class))).thenReturn(org.springframework.data.domain.Page.empty());
    }
    MockHttpSession session(){var session=new MockHttpSession();session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(userId,"Host"))));return session;}
    String body(String category){return """
        {"title":"Group","type":"ORDER","recruitmentStartsAt":"2099-01-01T00:00:00Z","recruitmentEndsAt":"2099-02-01T00:00:00Z","products":[{"name":"Product","unitPrice":10,"stockQuantity":2}]%s}
        """.formatted(category==null?"":",\"categoryId\":\""+category+"\"");}
    @Test void categoryTreeIsPublicAndUsesStableParentIds() throws Exception {
        mvc.perform(get("/api/categories")).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("manga"))
            .andExpect(jsonPath("$[1].parentId").value("manga")).andExpect(jsonPath("$[1].name").value("원피스"));
    }
    @Test void createsWithRootOrChildAndPreservesUnclassifiedLegacyRequests() throws Exception {
        for(String id:List.of("manga","manga-one-piece"))mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json").content(body(id)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.categoryId").value(id));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json").content(body(null)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.categoryId").isEmpty())
            .andExpect(jsonPath("$.groupBuy.purchaseType").isEmpty())
            .andExpect(jsonPath("$.groupBuy.purchaseCountry").isEmpty());
    }
    @Test void purchaseOriginIsValidatedAndReturnedWhenCreatingAGroup() throws Exception {
        String base=body(null).stripTrailing();base=base.substring(0,base.length()-1);
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(base+",\"purchaseType\":\"OVERSEAS\",\"purchaseCountry\":\"일본\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.purchaseType").value("OVERSEAS"))
            .andExpect(jsonPath("$.groupBuy.purchaseCountry").value("일본"));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(base+",\"purchaseType\":\"DOMESTIC\",\"purchaseCountry\":\"일본\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.purchaseType").value("DOMESTIC"))
            .andExpect(jsonPath("$.groupBuy.purchaseCountry").isEmpty());
        for (String fields:List.of("\"purchaseType\":\"OVERSEAS\"", "\"purchaseCountry\":\"일본\"", "\"purchaseType\":\"OTHER\""))
            mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
                .content(base+","+fields+'}')).andExpect(status().isBadRequest());
    }
    @Test void unknownCategoryAndFiltersAreRejected() throws Exception {
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json").content(body("unknown"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group-buys").param("categoryId","unknown")).andExpect(status().isBadRequest());
        verify(groups,never()).save(any());
    }
    @Test void legacySubmissionKeyHashStillReturnsOriginalGroupWithoutCreatingAgain() throws Exception {
        UUID key=UUID.randomUUID(),groupId=UUID.randomUUID();
        User owner=users.findById(userId).orElseThrow();
        GroupBuy group=new GroupBuy("Group",null,owner,GroupBuyStatus.RECRUITING,java.time.Instant.parse("2099-01-01T00:00:00Z"),java.time.Instant.parse("2099-02-01T00:00:00Z"),GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group,"id",groupId);
        String legacy="CreateRequest[title=Group, description=null, type=ORDER, recruitmentStartsAt=2099-01-01T00:00:00Z, recruitmentEndsAt=2099-02-01T00:00:00Z, products=[ProductRequest[name=Product, description=null, unitPrice=10, stockQuantity=2, slotCode=null, imageId=null]], coverImageId=null, submissionKey="+key+"]";
        group.setSubmission(key,EmailAccountService.hash(legacy),null);
        when(groups.findByLeader_IdAndSubmissionKey(userId,key)).thenReturn(Optional.of(group));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        String request=body(null).stripTrailing();request=request.substring(0,request.length()-1)+",\"submissionKey\":\""+key+"\"}";
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json").content(request)).andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.id").value(groupId.toString()));
        verify(groups,never()).save(any());verify(products,never()).saveAll(anyList());
    }
    @Test void bankRequestHashFromBeforePurchaseFieldsStillRetriesWithoutCreatingAgain() throws Exception {
        UUID key=UUID.randomUUID(),groupId=UUID.randomUUID();
        User owner=users.findById(userId).orElseThrow();
        GroupBuy group=new GroupBuy("Group",null,owner,GroupBuyStatus.RECRUITING,
            Instant.parse("2099-01-01T00:00:00Z"),Instant.parse("2099-02-01T00:00:00Z"),GroupBuyType.ORDER);
        ReflectionTestUtils.setField(group,"id",groupId);
        String oldRequest="CreateRequest[title=Group, description=null, type=ORDER, recruitmentStartsAt=2099-01-01T00:00:00Z, recruitmentEndsAt=2099-02-01T00:00:00Z, products=[ProductRequest[name=Product, description=null, unitPrice=10, stockQuantity=2, slotCode=null, imageId=null]], coverImageId=null, submissionKey="+key+", categoryId=null, bankName=TEST BANK, accountNumber=0000000000, accountHolder=TEST HOLDER]";
        group.setSubmission(key,EmailAccountService.hash(oldRequest),null);
        when(groups.findByLeader_IdAndSubmissionKey(userId,key)).thenReturn(Optional.of(group));
        when(groups.findByIdAndDeletedAtIsNull(groupId)).thenReturn(Optional.of(group));
        String base=body(null).stripTrailing();base=base.substring(0,base.length()-1);
        String bankFields=",\"submissionKey\":\""+key+"\",\"bankName\":\"TEST BANK\",\"accountNumber\":\"0000000000\",\"accountHolder\":\"TEST HOLDER\"";
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(base+bankFields+"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.groupBuy.id").value(groupId.toString()));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(base+bankFields+",\"purchaseType\":\"DOMESTIC\"}"))
            .andExpect(status().isConflict());
        verify(groups,never()).save(any());
    }
    @Test @SuppressWarnings({"unchecked","rawtypes"}) void parentFilterIncludesChildrenAndCombinesSearchAndStatus() throws Exception {
        mvc.perform(get("/api/group-buys").param("categoryId","manga").param("q","title").param("status","RECRUITING")).andExpect(status().isOk());
        var captor=org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);
        verify(groups).findAll(captor.capture(),any(org.springframework.data.domain.Pageable.class));
        var root=mock(jakarta.persistence.criteria.Root.class);var cb=mock(jakarta.persistence.criteria.CriteriaBuilder.class);var path=mock(jakarta.persistence.criteria.Path.class);var title=mock(jakarta.persistence.criteria.Path.class);
        when(root.get("categoryId")).thenReturn(path);when(root.get("title")).thenReturn(title);when(cb.lower(title)).thenReturn(title);
        captor.getValue().toPredicate(root,null,cb);
        verify(path).in(List.of("manga-one-piece","manga"));verify(cb).equal(root.get("status"),GroupBuyStatus.RECRUITING);verify(cb).like(title,"%title%",'\\');
    }
    @Test @SuppressWarnings({"unchecked","rawtypes"}) void threeLevelCategoryCanBeSelectedAndRootSearchIncludesGrandchildren() throws Exception {
        Category goods=new Category("hobby-goods","취미·굿즈",null,10);
        Category manga=new Category("manga","만화","hobby-goods",11);
        when(categories.findById(goods.getId())).thenReturn(Optional.of(goods));
        when(categories.findById(manga.getId())).thenReturn(Optional.of(manga));
        when(categories.findByParentId(goods.getId())).thenReturn(List.of(manga));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(body(child.getId()))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.groupBuy.categoryId").value(child.getId()));
        mvc.perform(get("/api/group-buys").param("categoryId",goods.getId())).andExpect(status().isOk());
        var captor=org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);
        verify(groups).findAll(captor.capture(),any(org.springframework.data.domain.Pageable.class));
        var root=mock(jakarta.persistence.criteria.Root.class);var cb=mock(jakarta.persistence.criteria.CriteriaBuilder.class);
        var path=mock(jakarta.persistence.criteria.Path.class);when(root.get("categoryId")).thenReturn(path);
        captor.getValue().toPredicate(root,null,cb);
        verify(path).in(List.of("manga","manga-one-piece","hobby-goods"));
    }
    @Test void categoryCyclesAndMissingParentsAreRejected() throws Exception {
        Category cycle=new Category("cycle","순환","manga-one-piece",12);
        when(categories.findById(cycle.getId())).thenReturn(Optional.of(cycle));
        when(categories.findById(parent.getId())).thenReturn(Optional.of(new Category("manga","만화","cycle",10)));
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(body(cycle.getId()))).andExpect(status().isBadRequest());
        when(categories.findById(cycle.getId())).thenReturn(Optional.empty());
        mvc.perform(post("/api/group-buys").session(session()).with(csrf()).contentType("application/json")
            .content(body(parent.getId()))).andExpect(status().isBadRequest());
    }
    @Test @SuppressWarnings({"unchecked","rawtypes"}) void recruitingListPredicateRequiresCurrentWindowAndExcludesConfirmedGroups() throws Exception {
        mvc.perform(get("/api/group-buys").param("status","RECRUITING")).andExpect(status().isOk());
        var captor=org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);
        verify(groups).findAll(captor.capture(),any(org.springframework.data.domain.Pageable.class));
        var root=mock(jakarta.persistence.criteria.Root.class);var query=mock(jakarta.persistence.criteria.CriteriaQuery.class);
        var subquery=mock(jakarta.persistence.criteria.Subquery.class);var product=mock(jakarta.persistence.criteria.Root.class);
        var cb=mock(jakarta.persistence.criteria.CriteriaBuilder.class);var path=mock(jakarta.persistence.criteria.Path.class);
        when(root.get(anyString())).thenReturn(path);when(product.get(anyString())).thenReturn(path);
        when(query.subquery(Integer.class)).thenReturn(subquery);when(subquery.from(Product.class)).thenReturn(product);
        when(subquery.select(any())).thenReturn(subquery);when(subquery.where(any(jakarta.persistence.criteria.Predicate[].class))).thenReturn(subquery);
        when(cb.literal(1)).thenReturn(mock(jakarta.persistence.criteria.Expression.class));
        captor.getValue().toPredicate(root,query,cb);
        verify(groups).findFullyConfirmedIds();
        verify(cb).lessThanOrEqualTo(eq(path),any(Instant.class));
        verify(cb).greaterThan(eq(path),any(Instant.class));
    }
    @Test @SuppressWarnings({"unchecked","rawtypes"}) void childFilterDoesNotBroadenToItsParent() throws Exception {
        mvc.perform(get("/api/group-buys").param("categoryId","manga-one-piece")).andExpect(status().isOk());
        var captor=org.mockito.ArgumentCaptor.forClass(org.springframework.data.jpa.domain.Specification.class);verify(groups).findAll(captor.capture(),any(org.springframework.data.domain.Pageable.class));
        var root=mock(jakarta.persistence.criteria.Root.class);var cb=mock(jakarta.persistence.criteria.CriteriaBuilder.class);var path=mock(jakarta.persistence.criteria.Path.class);when(root.get("categoryId")).thenReturn(path);
        captor.getValue().toPredicate(root,null,cb);verify(path).in(List.of("manga-one-piece"));
    }
}
