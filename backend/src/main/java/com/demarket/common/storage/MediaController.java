package com.demarket.common.storage;

import com.demarket.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/** Image uploads. The returned URL is then referenced by listings, profiles, chat messages, etc. */
@RestController
@RequestMapping("/api/v1/media")
@Tag(name = "Media")
public class MediaController {

    private final FileStorageService storage;

    public MediaController(FileStorageService storage) {
        this.storage = storage;
    }

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> uploadImage(@AuthenticationPrincipal AuthenticatedUser user,
                                           @RequestPart("file") MultipartFile file,
                                           @RequestParam(defaultValue = "LISTINGS") FileStorageService.Folder folder) {
        if (folder == FileStorageService.Folder.ADS && !user.isAdmin()) {
            throw com.demarket.common.exception.ApiException.forbidden("Only administrators can upload advertisement images.");
        }
        return Map.of("url", storage.storePublicImage(user.getUserId(), folder, file));
    }
}
