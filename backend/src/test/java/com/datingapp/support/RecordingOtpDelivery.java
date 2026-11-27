package com.datingapp.support;

import com.datingapp.auth.OtpChannel;
import com.datingapp.auth.OtpDelivery;
import com.datingapp.auth.OtpPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Test replacement for OTP delivery: remembers the last code sent to each destination. */
public class RecordingOtpDelivery implements OtpDelivery {

    private static final Logger log = LoggerFactory.getLogger(RecordingOtpDelivery.class);

    private final Map<String, String> lastCodeByDestination = new ConcurrentHashMap<>();

    @Override
    public void send(OtpChannel channel, String destination, OtpPurpose purpose, String code) {
        log.info("[TEST] {} {} code for {}: {}", channel, purpose, destination, code);
        lastCodeByDestination.put(destination, code);
    }

    public Optional<String> lastCode(String destination) {
        return Optional.ofNullable(lastCodeByDestination.get(destination));
    }

    public String requireLastCode(String destination) {
        return lastCode(destination).orElseThrow(() -> new AssertionError("No code was sent to " + destination));
    }
}
