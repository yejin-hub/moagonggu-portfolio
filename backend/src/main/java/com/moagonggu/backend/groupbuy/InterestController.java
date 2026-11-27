package com.moagonggu.backend.groupbuy;

import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me")
public class InterestController {
    private final InterestService service;
    public InterestController(InterestService service) { this.service = service; }

    @GetMapping("/favorites")
    public List<InterestService.SavedGroup> favorites(Authentication auth) { return service.favorites(auth); }
    @GetMapping("/favorites/{groupId}")
    public InterestService.State favoriteState(@PathVariable UUID groupId, Authentication auth) { return service.favoriteState(groupId, auth); }
    @PutMapping("/favorites/{groupId}")
    public InterestService.State favorite(@PathVariable UUID groupId, Authentication auth) { return service.favorite(groupId, auth); }
    @DeleteMapping("/favorites/{groupId}")
    public InterestService.State unfavorite(@PathVariable UUID groupId, Authentication auth) { return service.unfavorite(groupId, auth); }

    @GetMapping("/follows")
    public List<InterestService.FollowedHost> follows(Authentication auth) { return service.follows(auth); }
    @GetMapping("/follows/{hostId}")
    public InterestService.State followState(@PathVariable UUID hostId, Authentication auth) { return service.followState(hostId, auth); }
    @PutMapping("/follows/{hostId}")
    public InterestService.State follow(@PathVariable UUID hostId, Authentication auth) { return service.follow(hostId, auth); }
    @DeleteMapping("/follows/{hostId}")
    public InterestService.State unfollow(@PathVariable UUID hostId, Authentication auth) { return service.unfollow(hostId, auth); }

    @GetMapping("/recent-group-views")
    public List<InterestService.ViewedGroup> recent(Authentication auth) { return service.recent(auth); }
    @PostMapping("/recent-group-views/{groupId}")
    public ResponseEntity<Void> record(@PathVariable UUID groupId, Authentication auth) {
        service.recordView(groupId, auth); return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/recent-group-views/{groupId}")
    public ResponseEntity<Void> deleteRecent(@PathVariable UUID groupId, Authentication auth) {
        service.deleteRecent(groupId, auth); return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/recent-group-views")
    public ResponseEntity<Void> clearRecent(Authentication auth) {
        service.clearRecent(auth); return ResponseEntity.noContent().build();
    }
}
