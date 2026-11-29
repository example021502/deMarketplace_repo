package com.demarket.common.storage;

import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Object storage abstraction. Product images are public; identity/verification documents are private
 * and can only be read back through the application by authorised staff.
 */
public interface FileStorageService {

    /** Folders that public images may be stored in. */
    enum Folder {
        LISTINGS("listings"), CHAT("chat"), AVATARS("avatars"), BUSINESS("business"), ADS("ads");

        private final String path;

        Folder(String path) {
            this.path = path;
        }

        public String path() {
            return path;
        }
    }

    record StoredDocument(byte[] data, String contentType) {}

    /** Validates, optimises and stores an image; returns its public URL. */
    String storePublicImage(UUID ownerId, Folder folder, MultipartFile file);

    /** Validates and stores a verification document privately; returns an opaque key (never a URL). */
    String storePrivateDocument(UUID ownerId, MultipartFile file);

    StoredDocument loadPrivateDocument(String key);

    void deletePublic(String url);

    /** Base URL under which public files are served. */
    String publicBaseUrl();

    /** True when {@code url} is an image this user uploaded into the given folder (prevents hot-linking foreign URLs). */
    default boolean isOwnedImage(String url, UUID ownerId, Folder folder) {
        return url != null && url.startsWith(publicBaseUrl() + "/images/" + folder.path() + "/" + ownerId + "/");
    }
}
