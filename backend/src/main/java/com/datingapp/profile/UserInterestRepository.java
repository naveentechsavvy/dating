package com.datingapp.profile;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

interface UserInterestRepository extends JpaRepository<UserInterest, UserInterest.Key> {

    @Modifying(flushAutomatically = true)
    @Query("delete from UserInterest ui where ui.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
