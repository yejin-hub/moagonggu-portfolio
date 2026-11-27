package com.moagonggu.backend.groupbuy;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import static com.moagonggu.backend.groupbuy.GroupBuyDtos.MySummary;

@RestController
@RequestMapping("/api/me/group-buys")
public class MyGroupBuyController {
    private final GroupBuyService service;
    public MyGroupBuyController(GroupBuyService service) { this.service = service; }

    @GetMapping("/{id}/edit-policy")
    public GroupBuyService.EditPolicy editPolicy(@org.springframework.web.bind.annotation.PathVariable java.util.UUID id, Authentication authentication) {
        return service.editPolicy(id,authentication);
    }

    @GetMapping("/created")
    public List<MySummary> created(Authentication authentication) {
        return service.createdByCurrentUser(authentication);
    }

    @GetMapping("/participating")
    public List<MySummary> participating(Authentication authentication) {
        return service.participatedByCurrentUser(authentication);
    }
}
