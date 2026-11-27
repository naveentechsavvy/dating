package com.datingapp.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    Optional<User> findByPhoneE164(String phoneE164);

    @Query("select u.status from User u where u.id = :id")
    Optional<UserStatus> findStatus(@Param("id") UUID id);
}
