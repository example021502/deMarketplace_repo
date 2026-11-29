package com.demarket.business;

import com.demarket.business.BusinessDtos.*;
import com.demarket.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/businesses")
@Tag(name = "Businesses")
public class BusinessController {

    private final BusinessService service;

    public BusinessController(BusinessService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BusinessDto create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody BusinessRequest request) {
        return service.create(user.getUserId(), request);
    }

    @GetMapping("/me")
    public BusinessDto mine(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.getMine(user.getUserId());
    }

    @GetMapping("/{id}")
    public BusinessDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(id, user);
    }

    @PutMapping("/{id}")
    public BusinessDto update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                              @Valid @RequestBody BusinessRequest request) {
        return service.update(id, user.getUserId(), request);
    }

    /** Uploads a verification document (PDF/JPEG/PNG). Stored privately; only staff can review it. */
    @PostMapping(value = "/{id}/verification", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public VerificationDto submitVerification(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                              @RequestParam String type, @RequestPart("file") MultipartFile file) {
        return service.submitVerification(id, user.getUserId(), type, file);
    }

    @GetMapping("/{id}/verification")
    public List<VerificationDto> verifications(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.listVerifications(id, user.getUserId());
    }
}
