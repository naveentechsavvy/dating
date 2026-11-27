package com.datingapp.auth;

/**
 * Sends a one-time code to the user. Implementations throw an exception if the code could not be sent.
 */
public interface OtpDelivery {

    void send(OtpChannel channel, String destination, OtpPurpose purpose, String code);
}
