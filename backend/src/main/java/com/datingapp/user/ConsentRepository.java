package com.datingapp.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface ConsentRepository extends JpaRepository<Consent, UUID> {

    boolean existsByUserIdAndConsentTypeAndPolicyVersion(UUID userId, Consent.Type consentType, String policyVersion);
}
