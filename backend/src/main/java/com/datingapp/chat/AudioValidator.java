package com.datingapp.chat;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Accepts only real audio containers, detected from the bytes: MP4/M4A (AAC, what the app records) and Ogg
 * (Opus). Anything else, including files that merely claim an audio content type, is rejected.
 */
@Component
class AudioValidator {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_DURATION_MS = 120_000;

    record Audio(byte[] bytes, String contentType, String extension, int durationMs) {
    }

    Audio validate(byte[] data, int durationMs) {
        if (data == null || data.length < 12 || data.length > MAX_BYTES
                || durationMs < 1 || durationMs > MAX_DURATION_MS) {
            throw new ApiException(ErrorCode.INVALID_AUDIO);
        }
        // ISO base media file (M4A/MP4): bytes 4-7 are "ftyp".
        if (data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            return new Audio(data, "audio/mp4", ".m4a", durationMs);
        }
        if (data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S') {
            return new Audio(data, "audio/ogg", ".ogg", durationMs);
        }
        throw new ApiException(ErrorCode.INVALID_AUDIO);
    }
}
