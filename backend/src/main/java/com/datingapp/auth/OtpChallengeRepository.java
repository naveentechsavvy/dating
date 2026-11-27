package com.datingapp.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface OtpChallengeRepository extends JpaRepository<OtpChallenge, UUID> {

    /** Locks the challenge so concurrent guesses are counted one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from OtpChallenge c where c.id = :id")
    Optional<OtpChallenge> findForUpdate(@Param("id") UUID id);

    Optional<OtpChallenge> findFirstByDestinationAndPurposeOrderByCreatedAtDesc(String destination,
                                                                               OtpPurpose purpose);

    /** Closes earlier open challenges so only the newest code works. */
    @Modifying
    @Query("""
            update OtpChallenge c set c.expiresAt = :now
            where c.destination = :destination and c.purpose = :purpose
              and c.consumedAt is null and c.expiresAt > :now""")
    int expireOpen(@Param("destination") String destination, @Param("purpose") OtpPurpose purpose,
                   @Param("now") Instant now);
}
