package com.moagonggu.backend.order;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
@RestController
public class RefundController{
    private final RefundService service;
    public RefundController(RefundService service){this.service=service;}
    @GetMapping("/api/me/orders/{id}/refund") public RefundService.Detail detail(@PathVariable UUID id,Authentication auth){return service.detail(id,auth);}
    @PostMapping("/api/me/orders/{id}/refund") public RefundService.Detail create(@PathVariable UUID id,@Valid @RequestBody RefundService.Create request,Authentication auth){return service.create(id,request,auth);}
    @GetMapping("/api/me/group-buys/{id}/refunds") public List<RefundService.Summary> list(@PathVariable UUID id,Authentication auth){return service.list(id,auth);}
    @PostMapping("/api/me/orders/{id}/refund/review") public RefundService.Summary review(@PathVariable UUID id,@Valid @RequestBody RefundService.Review request,Authentication auth){return service.review(id,request,auth);}
    @PostMapping("/api/me/orders/{id}/refund/complete") public RefundService.Summary complete(@PathVariable UUID id,@Valid @RequestBody RefundService.Decision request,Authentication auth){return service.complete(id,request,auth);}
    @PostMapping("/api/me/orders/{id}/refund/reject") public RefundService.Summary reject(@PathVariable UUID id,@Valid @RequestBody RefundService.Decision request,Authentication auth){return service.reject(id,request,auth);}
}
