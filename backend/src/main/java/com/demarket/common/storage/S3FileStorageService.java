package com.demarket.common.storage;

import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.net.URI;
import java.util.UUID;

/**
 * S3-compatible storage (AWS S3, MinIO, DigitalOcean Spaces, Cloudflare R2...).
 * Public images live under {@code images/}, private documents under {@code private/} and are never public.
 */
@Service
@ConditionalOnProperty(name = "demarket.storage.type", havingValue = "s3")
public class S3FileStorageService implements FileStorageService {

    private final AppProperties props;
    private final ImageProcessor images;
    private final S3Client s3;
    private final String bucket;

    public S3FileStorageService(AppProperties props, ImageProcessor images) {
        this.props = props;
        this.images = images;
        AppProperties.S3 cfg = props.getStorage().getS3();
        if (cfg.getBucket() == null || cfg.getBucket().isBlank()) {
            throw new IllegalStateException("demarket.storage.s3.bucket is required when storage.type=s3");
        }
        this.bucket = cfg.getBucket();
        var builder = S3Client.builder()
                .region(Region.of(cfg.getRegion()))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(cfg.isPathStyle()).build());
        if (cfg.getAccessKey() != null && !cfg.getAccessKey().isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(cfg.getAccessKey(), cfg.getSecretKey())));
        }
        if (cfg.getEndpoint() != null && !cfg.getEndpoint().isBlank()) {
            builder.endpointOverride(URI.create(cfg.getEndpoint()));
        }
        this.s3 = builder.build();
    }

    @Override
    public String storePublicImage(UUID ownerId, Folder folder, MultipartFile file) {
        byte[] data = images.optimiseImage(file);
        String key = "images/" + folder.path() + "/" + ownerId + "/" + UUID.randomUUID() + ".jpg";
        put(key, data, "image/jpeg", false);
        return publicBaseUrl() + "/" + key;
    }

    @Override
    public String storePrivateDocument(UUID ownerId, MultipartFile file) {
        byte[] data = images.readBytes(file, props.getStorage().getMaxDocumentBytes());
        String ext;
        String type;
        if (images.isPdf(data)) { ext = "pdf"; type = "application/pdf"; }
        else if (images.isJpeg(data)) { ext = "jpg"; type = "image/jpeg"; }
        else if (images.isPng(data)) { ext = "png"; type = "image/png"; }
        else throw ApiException.badRequest("UNSUPPORTED_DOCUMENT", "Documents must be PDF, JPEG or PNG files.");
        String key = "private/documents/" + ownerId + "/" + UUID.randomUUID() + "." + ext;
        put(key, data, type, true);
        return key;
    }

    @Override
    public StoredDocument loadPrivateDocument(String key) {
        if (!key.startsWith("private/")) throw ApiException.notFound("Document not found.");
        try {
            var res = s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build());
            return new StoredDocument(res.asByteArray(), res.response().contentType());
        } catch (NoSuchKeyException e) {
            throw ApiException.notFound("Document not found.");
        }
    }

    @Override
    public void deletePublic(String url) {
        if (url == null || !url.startsWith(publicBaseUrl() + "/")) return;
        String key = url.substring(publicBaseUrl().length() + 1);
        if (key.startsWith("images/")) {
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
        }
    }

    @Override
    public String publicBaseUrl() {
        return LocalFileStorageService.stripTrailingSlash(props.getStorage().getPublicBaseUrl());
    }

    private void put(String key, byte[] data, String contentType, boolean encrypt) {
        try {
            var req = PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType)
                    .cacheControl(encrypt ? "no-store" : "public, max-age=31536000, immutable");
            if (encrypt) req.serverSideEncryption(ServerSideEncryption.AES256);
            s3.putObject(req.build(), RequestBody.fromBytes(data));
        } catch (RuntimeException e) {
            throw ApiException.unavailable("File storage is temporarily unavailable.");
        }
    }

    @PreDestroy
    void close() {
        s3.close();
    }
}
