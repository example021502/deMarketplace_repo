package com.demarket.user;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import com.demarket.user.UserDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.getMe(user.getUserId());
    }

    @PutMapping("/me")
    public UserDto updateMe(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody UpdateProfileRequest request) {
        return service.updateMe(user.getUserId(), request);
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserDto avatar(@AuthenticationPrincipal AuthenticatedUser user, @RequestPart("file") MultipartFile file) {
        return service.updateAvatar(user.getUserId(), file);
    }

    /** FR-AUTH-007: deactivate the caller's account. */
    @DeleteMapping("/me")
    public MessageResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user) {
        service.deactivate(user.getUserId());
        return MessageResponse.of("Your account has been deactivated.");
    }

    @GetMapping("/me/blocks")
    public List<BlockedUserDto> blocked(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.listBlocked(user.getUserId());
    }

    @PostMapping("/me/blocks/{userId}")
    public MessageResponse block(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID userId) {
        service.block(user.getUserId(), userId);
        return MessageResponse.of("User blocked.");
    }

    @DeleteMapping("/me/blocks/{userId}")
    public MessageResponse unblock(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID userId) {
        service.unblock(user.getUserId(), userId);
        return MessageResponse.of("User unblocked.");
    }

    /** Public seller profile (guests allowed). */
    @GetMapping("/{id}")
    public PublicUserDto publicProfile(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.getPublic(id);
    }
}
