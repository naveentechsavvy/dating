package com.datingapp.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Stable error codes shared by all modules. Feature modules add codes here as they are implemented.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "The request contains invalid data."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request body could not be read."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have permission to perform this action."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "The requested resource was not found."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This HTTP method is not supported for this resource."),
    CONFLICT(HttpStatus.CONFLICT, "The request conflicts with the current state of the resource."),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The uploaded file is too large."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This content type is not supported."),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please try again later."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred."),

    // --- auth ---
    ACCOUNT_ALREADY_EXISTS(HttpStatus.CONFLICT, "An account with these details already exists. Try signing in."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "The email, phone number or password is incorrect."),
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "This account is suspended. Contact support for help."),
    ACCOUNT_BANNED(HttpStatus.FORBIDDEN, "This account has been banned."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Your session has expired. Please sign in again."),
    OTP_INVALID(HttpStatus.BAD_REQUEST, "The code is incorrect."),
    OTP_EXPIRED(HttpStatus.BAD_REQUEST, "The code has expired or was already used. Request a new code."),
    OTP_ATTEMPTS_EXCEEDED(HttpStatus.BAD_REQUEST, "Too many incorrect attempts. Request a new code."),
    OTP_RESEND_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "Please wait before requesting another code."),
    OTP_DELIVERY_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "We couldn't send the code. Please try again shortly."),
    SMS_UNAVAILABLE(HttpStatus.BAD_REQUEST, "Sign-up with a phone number is not available yet. Use an email address."),

    // --- profile ---
    PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "Create your profile first."),
    AGE_REQUIREMENT_NOT_MET(HttpStatus.BAD_REQUEST, "You must be at least 18 years old to use this app."),
    INVALID_INTEREST(HttpStatus.BAD_REQUEST, "One or more selected interests are not available."),
    INVALID_PROMPT(HttpStatus.BAD_REQUEST, "One or more prompts are not available. Choose up to 3 different prompts."),
    BOOST_UNAVAILABLE(HttpStatus.CONFLICT, "You can boost once a day. Try again later."),
    CONTACTS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Hiding from contacts is not available right now."),

    // --- media ---
    PHOTO_LIMIT_REACHED(HttpStatus.CONFLICT, "You can add up to 6 photos. Remove one to add another."),
    INVALID_IMAGE(HttpStatus.BAD_REQUEST, "Upload a JPEG or PNG photo of at least 200 × 200 pixels."),
    STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Photo storage is temporarily unavailable. Please try again."),

    // --- matching ---
    PROFILE_INCOMPLETE(HttpStatus.CONFLICT, "Finish your profile to see and like people."),
    ALREADY_SWIPED(HttpStatus.CONFLICT, "You've already responded to this person."),
    DAILY_SUPER_LIKE_LIMIT(HttpStatus.TOO_MANY_REQUESTS, "You've used today's Super Likes. You get more tomorrow."),
    INVALID_LIKE_TARGET(HttpStatus.BAD_REQUEST, "That photo or prompt is no longer on this profile."),
    NOTHING_TO_UNDO(HttpStatus.CONFLICT, "There is nothing to undo. Only your last pass can be undone."),
    PREMIUM_REQUIRED(HttpStatus.FORBIDDEN, "This is a Premium feature."),

    // --- chat ---
    INVALID_AUDIO(HttpStatus.BAD_REQUEST, "Voice messages must be M4A/AAC or Ogg audio, up to 2 minutes and 2 MB."),
    INVALID_ICEBREAKER(HttpStatus.BAD_REQUEST, "That icebreaker is no longer available."),
    INVALID_REACTION(HttpStatus.BAD_REQUEST, "Choose one of the available reactions."),
    MESSAGE_NEEDS_CONFIRMATION(HttpStatus.UNPROCESSABLE_CONTENT,
            "This message may be hurtful. Are you sure you want to send it?"),

    // --- verification ---
    VERIFICATION_PENDING(HttpStatus.CONFLICT, "Your selfie is already waiting for review."),
    ALREADY_VERIFIED(HttpStatus.CONFLICT, "Your profile is already verified."),

    // --- premium ---
    PAYMENTS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Purchases are not available right now."),
    ALREADY_PREMIUM(HttpStatus.CONFLICT, "You already have an active Premium plan."),
    DAILY_LIKE_LIMIT(HttpStatus.TOO_MANY_REQUESTS,
            "You've used today's likes. They reset at midnight UTC, or get Premium for unlimited likes.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
