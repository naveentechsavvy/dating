package com.datingapp.media;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface PhotoRepository extends JpaRepository<Photo, UUID> {

    List<Photo> findByUserIdOrderByPositionAsc(UUID userId);

    List<Photo> findByUserIdInOrderByPositionAsc(Collection<UUID> userIds);

    long countByUserId(UUID userId);

    Optional<Photo> findByIdAndUserId(UUID id, UUID userId);

    // Reordering is done with bulk updates in a fixed order: clear the primary flag, move positions
    // (the position unique constraint is DEFERRABLE, so temporary duplicates are allowed), then set the
    // new primary. Entity updates could be flushed in any order and briefly violate the one-primary index.

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Photo p set p.primary = false where p.userId = :userId and p.primary = true")
    int clearPrimary(@Param("userId") UUID userId);

    @Modifying
    @Query("update Photo p set p.position = :position where p.id = :id and p.userId = :userId")
    int updatePosition(@Param("userId") UUID userId, @Param("id") UUID id, @Param("position") short position);

    @Modifying(clearAutomatically = true)
    @Query("update Photo p set p.primary = true where p.userId = :userId and p.position = 0")
    int markFirstAsPrimary(@Param("userId") UUID userId);

    @Modifying(clearAutomatically = true)
    @Query(value = "UPDATE user_photos SET moderation_status = :status, updated_at = now() WHERE id = :id",
            nativeQuery = true)
    int updateModeration(@Param("id") UUID id, @Param("status") String status);

    @Modifying(clearAutomatically = true)
    @Query("update Photo p set p.privacy = :privacy where p.id = :id and p.userId = :userId")
    int updatePrivacy(@Param("userId") UUID userId, @Param("id") UUID id, @Param("privacy") String privacy);
}
