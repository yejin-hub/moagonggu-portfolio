package com.moagonggu.backend.groupbuy;
import com.moagonggu.backend.domain.enums.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import static com.moagonggu.backend.groupbuy.GroupBuyDtos.*;

@RestController
@RequestMapping("/api/group-buys")
public class GroupBuyController {
    private final GroupBuyService service;
    private final SearchAnalyticsService searchAnalytics;
    public GroupBuyController(GroupBuyService service,SearchAnalyticsService searchAnalytics) {
        this.service=service; this.searchAnalytics=searchAnalytics;
    }
    @PostMapping
    public ResponseEntity<Detail> create(@Valid @RequestBody CreateRequest request,Authentication authentication) {
        Detail result=service.create(request,authentication);
        return ResponseEntity.created(URI.create("/api/group-buys/"+result.groupBuy().id())).body(result);
    }
    @PutMapping("/{id}")
    public Detail update(@PathVariable UUID id,@Valid @RequestBody UpdateRequest request,Authentication authentication) {
        return service.update(id,request,authentication);
    }
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id,Authentication authentication) {
        service.delete(id,authentication);
        return ResponseEntity.noContent().build();
    }
    @GetMapping
    public PageResponse list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,
        @RequestParam(required=false) GroupBuyStatus status,@RequestParam(required=false) GroupBuyType type,
        @RequestParam(required=false) GroupBuyProgressStatus progressStatus,
        @RequestParam(defaultValue="") String q,@RequestParam(required=false) String categoryId,
        @RequestParam(defaultValue="latest") String sort,
        Authentication authentication,HttpServletRequest request) {
        PageResponse response=service.list(page,size,status,type,q,categoryId,progressStatus,sort);
        if(page==0 && !q.isBlank()) {
            try { searchAnalytics.record(q,authentication,request); }
            catch(org.springframework.dao.DataIntegrityViolationException ignored) { /* concurrent duplicate */ }
        }
        return response;
    }
    @GetMapping("/search/suggestions")
    public List<SearchSuggestion> autocomplete(@RequestParam(defaultValue="") String q,
        @RequestParam(required=false) GroupBuyStatus status,@RequestParam(required=false) GroupBuyProgressStatus progressStatus,
        @RequestParam(required=false) String categoryId) {
        return service.autocomplete(q,status,progressStatus,categoryId);
    }
    @GetMapping("/search/similar")
    public List<SearchSuggestion> similar(@RequestParam(defaultValue="") String q,
        @RequestParam(required=false) GroupBuyStatus status,@RequestParam(required=false) GroupBuyProgressStatus progressStatus,
        @RequestParam(required=false) String categoryId) {
        return service.similar(q,status,progressStatus,categoryId);
    }
    @GetMapping("/search/popular")
    public List<SearchAnalyticsService.PopularSearch> popular() { return searchAnalytics.popular(); }
    @GetMapping("/{id}")
    public Detail detail(@PathVariable UUID id) { return service.detail(id); }
}
