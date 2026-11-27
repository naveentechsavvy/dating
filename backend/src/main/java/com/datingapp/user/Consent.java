package com.datingapp.user;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A record that the user accepted a policy version (Terms, Privacy Policy, ...). */
@Entity
@Table(name = "consents")
class Consent {

    enum Type { TERMS, PRIVACY_POLICY, LOCATION, MARKETING }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID userId;

    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Type consentType;

    private String policyVersion;
    private Instant grantedAt;
    private Instant withdrawnAt;

    protected Consent() {
    }

    Consent(UUID userId, Type consentType, String policyVersion, Instant grantedAt) {
        this.userId = userId;
        this.consentType = consentType;
        this.policyVersion = policyVersion;
        this.grantedAt = grantedAt;
    }
}
