package com.datingapp.media;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * Private object storage shared by modules that keep files (photos, voice messages, selfies).
 * Objects are never public; the API streams them to authorised users.
 */
@Component
public class ObjectStorage {

    private static final Logger log = LoggerFactory.getLogger(ObjectStorage.class);

    private final S3Client s3;
    private final String bucket;

    ObjectStorage(S3Client s3, StorageConfig.StorageProperties properties) {
        this.s3 = s3;
        this.bucket = properties.bucket();
    }

    /** Creates the bucket on startup if needed. A storage outage must not stop the API from starting. */
    @EventListener(ApplicationReadyEvent.class)
    void ensureBucket() {
        try {
            if (bucketExists()) {
                return;
            }
            s3.createBucket(b -> b.bucket(bucket));
            log.info("Created storage bucket '{}'", bucket);
        } catch (SdkException e) {
            log.warn("Storage is not reachable; photo uploads will fail until it is: {}", e.getMessage());
        }
    }

    private boolean bucketExists() {
        try {
            s3.headBucket(b -> b.bucket(bucket));
            return true;
        } catch (NoSuchBucketException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    public void put(String key, byte[] content, String contentType) {
        try {
            s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(content));
        } catch (SdkException e) {
            log.error("Failed to store object {}", key, e);
            throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
        }
    }

    public byte[] get(String key) {
        try {
            return s3.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray();
        } catch (NoSuchKeyException e) {
            log.error("Object {} is missing from storage", key);
            throw new ApiException(ErrorCode.NOT_FOUND);
        } catch (SdkException e) {
            log.error("Failed to read object {}", key, e);
            throw new ApiException(ErrorCode.STORAGE_UNAVAILABLE);
        }
    }

    /** Best effort: a failure leaves an orphaned object behind, which is logged for cleanup. */
    public void deleteQuietly(String key) {
        try {
            s3.deleteObject(b -> b.bucket(bucket).key(key));
        } catch (SdkException e) {
            log.warn("Failed to delete object {}; it is now orphaned: {}", key, e.getMessage());
        }
    }
}
