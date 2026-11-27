package com.moagonggu.backend.storage;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;
public interface ImageUploadRepository extends JpaRepository<ImageUpload,UUID> {
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ImageUpload i where i.id=:id")
    Optional<ImageUpload> lockById(@Param("id") UUID id);
    List<ImageUpload> findTop100ByAttachedGroupIdIsNullAndCreatedAtBeforeOrderByCreatedAtAsc(Instant before);
}
