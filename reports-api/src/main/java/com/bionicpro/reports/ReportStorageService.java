package com.bionicpro.reports;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * Stores prepared reports in S3 (MinIO) and builds the CDN link.
 *
 * Storage layout for fast lookup and natural cache invalidation:
 *   reports/{userId}/{processedUntil}.json
 * The object key carries the ETL watermark. While the watermark does not move the report is
 * identical, so the same key (and the same CDN url) is reused and the CDN keeps serving from
 * cache. When the ETL advances the watermark a brand new key appears, which is a fresh CDN
 * url, so the cache is effectively invalidated without any purge call.
 */
@Service
public class ReportStorageService {

    private final String endpoint;
    private final String bucket;
    private final String accessKey;
    private final String secretKey;
    private final String cdnBaseUrl;
    private S3Client s3;

    public ReportStorageService(
            @Value("${s3.endpoint:http://minio:9000}") String endpoint,
            @Value("${s3.bucket:reports}") String bucket,
            @Value("${s3.access-key:minioadmin}") String accessKey,
            @Value("${s3.secret-key:minioadmin}") String secretKey,
            @Value("${cdn.base-url:http://localhost:8090}") String cdnBaseUrl) {
        this.endpoint = endpoint;
        this.bucket = bucket;
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.cdnBaseUrl = cdnBaseUrl;
    }

    @PostConstruct
    void init() {
        this.s3 = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                // MinIO needs path style access
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }

    public String objectKey(String userId, LocalDate processedUntil) {
        return "reports/" + userId + "/" + processedUntil + ".json";
    }

    public boolean exists(String key) {
        try {
            s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    public void put(String key, String json) {
        s3.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType("application/json")
                        .build(),
                RequestBody.fromString(json, StandardCharsets.UTF_8));
    }

    /** CDN url that the frontend will use to download the report. */
    public String cdnUrl(String key) {
        return cdnBaseUrl + "/" + bucket + "/" + key;
    }
}
