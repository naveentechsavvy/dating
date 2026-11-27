package com.datingapp;

import com.datingapp.support.MutableClock;
import com.datingapp.support.RecordingOtpDelivery;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Throwaway containers matching the images used in infrastructure/docker-compose.yml, so tests
 * exercise real PostgreSQL/PostGIS, Valkey and S3 behaviour rather than in-memory substitutes.
 * Also replaces OTP delivery with a recorder and the clock with one tests can move forward.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    // Same image as docker-compose.yml (official MinIO images are no longer published).
    private static final String MINIO_IMAGE =
            "cgr.dev/chainguard/minio@sha256:304e0bbeb70a9aa0c40ff26d5a9c0a24296019c6d326ba8b75214fb73441d6e9";
    private static final String MINIO_USER = "test-minio-user";
    private static final String MINIO_PASSWORD = "test-minio-password";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgis/postgis:17-3.5")
                .asCompatibleSubstituteFor("postgres"));
    }

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> valkeyContainer() {
        return new GenericContainer<>(DockerImageName.parse("valkey/valkey:8.1-alpine")).withExposedPorts(6379);
    }

    @Bean
    GenericContainer<?> minioContainer() {
        return new GenericContainer<>(DockerImageName.parse(MINIO_IMAGE))
                .withCommand("server", "/data")
                .withEnv("MINIO_ROOT_USER", MINIO_USER)
                .withEnv("MINIO_ROOT_PASSWORD", MINIO_PASSWORD)
                .withExposedPorts(9000)
                .waitingFor(Wait.forHttp("/minio/health/live").forPort(9000));
    }

    @Bean
    DynamicPropertyRegistrar storageProperties(@Qualifier("minioContainer") GenericContainer<?> minio) {
        return registry -> {
            registry.add("app.storage.endpoint", () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
            registry.add("app.storage.access-key", () -> MINIO_USER);
            registry.add("app.storage.secret-key", () -> MINIO_PASSWORD);
            registry.add("app.storage.bucket", () -> "test-media");
        };
    }

    @Bean
    @Primary
    RecordingOtpDelivery recordingOtpDelivery() {
        return new RecordingOtpDelivery();
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }
}
