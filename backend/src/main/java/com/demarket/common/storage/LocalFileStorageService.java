package com.demarket.common.storage;

import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Development / single-server storage on the local file system. */
@Service
@ConditionalOnProperty(name = "demarket.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalFileStorageService implements FileStorageService {

    private final AppProperties props;
    private final ImageProcessor images;
    private final Path publicRoot;
    private final Path privateRoot;

    public LocalFileStorageService(AppProperties props, ImageProcessor images) {
        this.props = props;
        this.images = images;
        this.publicRoot = Path.of(props.getStorage().getLocalDir()).toAbsolutePath().normalize();
        this.privateRoot = Path.of(props.getStorage().getPrivateDir()).toAbsolutePath().normalize();
    }

    @Override
    public String storePublicImage(UUID ownerId, Folder folder, MultipartFile file) {
        byte[] data = images.optimiseImage(file);
        String key = "images/" + folder.path() + "/" + ownerId + "/" + UUID.randomUUID() + ".jpg";
        write(publicRoot, key, data);
        return publicBaseUrl() + "/" + key;
    }

    @Override
    public String storePrivateDocument(UUID ownerId, MultipartFile file) {
        byte[] data = images.readBytes(file, props.getStorage().getMaxDocumentBytes());
        String ext;
        if (images.isPdf(data)) ext = "pdf";
        else if (images.isJpeg(data)) ext = "jpg";
        else if (images.isPng(data)) ext = "png";
        else throw ApiException.badRequest("UNSUPPORTED_DOCUMENT", "Documents must be PDF, JPEG or PNG files.");
        String key = "documents/" + ownerId + "/" + UUID.randomUUID() + "." + ext;
        write(privateRoot, key, data);
        return key;
    }

    @Override
    public StoredDocument loadPrivateDocument(String key) {
        Path p = privateRoot.resolve(key).normalize();
        if (!p.startsWith(privateRoot) || !Files.isRegularFile(p)) {
            throw ApiException.notFound("Document not found.");
        }
        try {
            String type = key.endsWith(".pdf") ? "application/pdf" : key.endsWith(".png") ? "image/png" : "image/jpeg";
            return new StoredDocument(Files.readAllBytes(p), type);
        } catch (IOException e) {
            throw ApiException.notFound("Document not found.");
        }
    }

    @Override
    public void deletePublic(String url) {
        if (url == null || !url.startsWith(publicBaseUrl() + "/")) return;
        Path p = publicRoot.resolve(url.substring(publicBaseUrl().length() + 1)).normalize();
        if (p.startsWith(publicRoot)) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException ignored) {
                // best effort
            }
        }
    }

    @Override
    public String publicBaseUrl() {
        return stripTrailingSlash(props.getStorage().getPublicBaseUrl());
    }

    private void write(Path root, String key, byte[] data) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw ApiException.badRequest("INVALID_PATH", "Invalid file path.");
        }
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, data);
        } catch (IOException e) {
            throw ApiException.unavailable("File storage is temporarily unavailable.");
        }
    }

    static String stripTrailingSlash(String s) {
        return s != null && s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
