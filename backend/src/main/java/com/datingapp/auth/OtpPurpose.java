package com.datingapp.auth;

/** Mirrors the otp_challenges.purpose CHECK constraint. Phase 3 uses REGISTRATION and PASSWORD_RESET. */
public enum OtpPurpose { REGISTRATION, LOGIN, PASSWORD_RESET, ACCOUNT_DELETION, CONTACT_CHANGE }
