package com.moagonggu.backend.storage;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@Service
public class ImageService {
    private static final Logger logger=LoggerFactory.getLogger(ImageService.class);
    private final ImageUploadRepository images;
    private final SupabaseStorage storage;
    public ImageService(ImageUploadRepository images,SupabaseStorage storage) { this.images=images; this.storage=storage; }
    // Reserve durable metadata before any remote write; failures remain discoverable for cleanup.
    public ImageUpload upload(UUID owner,byte[] data) {
        var format=ImageFiles.validate(data); UUID id=UUID.randomUUID();
        String key=owner+"/"+id+"."+format.extension();
        ImageUpload image;
        try { image=images.saveAndFlush(new ImageUpload(id,owner,key,storage.publicUrl(key))); }
        catch(DataAccessException failure) {
            logger.warn("Image upload metadata persistence failed (error type: database_error)");
            throw failure;
        }
        try { storage.upload(key,data,format.mime()); return image; }
        catch(RuntimeException failure) {
            try { storage.delete(key); images.delete(image); }
            catch(RuntimeException cleanup) { logger.warn("Image upload compensation deferred (error type: cleanup_failure)"); }
            throw failure;
        }
    }
    @Transactional
    public String attach(UUID id,UUID owner,UUID group) {
        if(id==null) return null;
        ImageUpload image=images.lockById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,"Image not found"));
        if(!owner.equals(image.getOwnerId()) || (image.getAttachedGroupId()!=null && !group.equals(image.getAttachedGroupId())))
            throw new AccessDeniedException("Image belongs to another member or group");
        image.attach(group); return image.getPublicUrl();
    }
    @Transactional
    public void cleanup(UUID id) {
        images.lockById(id).filter(i -> i.getAttachedGroupId()==null).ifPresent(image -> {
            storage.delete(image.getObjectKey()); images.delete(image);
        });
    }
}
