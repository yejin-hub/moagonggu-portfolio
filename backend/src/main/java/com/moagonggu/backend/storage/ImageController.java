package com.moagonggu.backend.storage;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.UUID;
@RestController
public class ImageController {
    private final ImageService images;
    private final CurrentUserResolver users;
    private final com.moagonggu.backend.auth.AuthRequestLimiter limiter;
    public ImageController(ImageService images,CurrentUserResolver users,com.moagonggu.backend.auth.AuthRequestLimiter limiter) { this.images=images; this.users=users; this.limiter=limiter; }
    public record Uploaded(UUID id,String url) {}
    @PostMapping(value="/api/images",consumes="multipart/form-data")
    public Uploaded upload(@RequestParam("file") MultipartFile file,Authentication authentication) throws IOException {
        var user=users.requireConfigured(authentication);
        limiter.check("image:"+user.getId(),120);
        if(file.getSize()>5*1024*1024) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONTENT_TOO_LARGE,"Maximum image size is 5MB");
        byte[] bytes;
        try(var input=file.getInputStream()) { bytes=input.readNBytes(5*1024*1024+1); }
        var image=images.upload(user.getId(),bytes); return new Uploaded(image.getId(),image.getPublicUrl());
    }
}
