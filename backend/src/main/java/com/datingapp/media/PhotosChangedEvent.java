package com.datingapp.media;

import java.util.UUID;

/**
 * Published inside the transaction whenever a user's photos are added, removed or reordered,
 * so other modules (for example profile completion) can react without depending on media internals.
 */
public record PhotosChangedEvent(UUID userId) {
}
