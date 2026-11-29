package com.demarket.common.security;

import java.security.Principal;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * The authenticated caller, built from the verified JWT.
 * <p>
 * Every controller receives it with {@code @AuthenticationPrincipal AuthenticatedUser user};
 * {@link #getUserId()} is the {@code user_id} claim of the access token. For anonymous (guest) requests
 * on public endpoints the parameter is {@code null}.
 */
public final class AuthenticatedUser implements Principal {

    private final UUID userId;
    private final String email;
    private final String accountType;
    private final Set<String> roles;

    public AuthenticatedUser(UUID userId, String email, String accountType, Collection<String> roles) {
        this.userId = userId;
        this.email = email;
        this.accountType = accountType;
        this.roles = Set.copyOf(roles);
    }

    /** The current user's id, taken from the token subject. */
    public UUID getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public String getAccountType() {
        return accountType;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean isAdmin() {
        return hasRole("ADMIN");
    }

    public boolean isModerator() {
        return hasRole("MODERATOR") || isAdmin();
    }

    /** Principal name = user id; used for STOMP user destinations. */
    @Override
    public String getName() {
        return userId.toString();
    }

    @Override
    public String toString() {
        return "AuthenticatedUser[" + userId + "]";
    }
}
