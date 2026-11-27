package com.moagonggu.backend.storage;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;
import java.time.Instant;
@Configuration @EnableScheduling
public class ImageCleanup {
    private final ImageUploadRepository images;
    private final ImageService service;
    public ImageCleanup(ImageUploadRepository images,ImageService service) { this.images=images; this.service=service; }
    @Scheduled(fixedDelay=3600000,initialDelay=3600000)
    public void run() {
        for(var image:images.findTop100ByAttachedGroupIdIsNullAndCreatedAtBeforeOrderByCreatedAtAsc(Instant.now().minusSeconds(7*86400))) {
            try { service.cleanup(image.getId()); }
            catch(RuntimeException error) { org.slf4j.LoggerFactory.getLogger(ImageCleanup.class).warn("Pending image cleanup deferred: {}",image.getId()); }
        }
    }
}
