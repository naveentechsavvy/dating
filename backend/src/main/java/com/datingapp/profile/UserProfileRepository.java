package com.datingapp.profile;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {

    /** Coordinates must already be rounded by the caller; exact positions are never stored. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE user_profiles
               SET location = ST_SetSRID(ST_MakePoint(:longitude, :latitude), 4326)::geography
             WHERE user_id = :userId""", nativeQuery = true)
    int updateLocation(@Param("userId") UUID userId, @Param("latitude") double latitude,
                       @Param("longitude") double longitude);

    @Query(value = """
            SELECT ST_Y(location::geometry) AS latitude, ST_X(location::geometry) AS longitude
              FROM user_profiles
             WHERE user_id = :userId AND location IS NOT NULL""", nativeQuery = true)
    Optional<StoredLocation> findLocation(@Param("userId") UUID userId);

    interface StoredLocation {
        double getLatitude();

        double getLongitude();
    }
}
