package com.demarket.auth;

import com.demarket.user.Role;
import com.demarket.user.User;
import com.demarket.user.UserProfile;
import com.demarket.user.UserRepositories.RoleRepository;
import com.demarket.user.UserRepositories.UserProfileRepository;
import com.demarket.user.UserRepositories.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

/**
 * Creates the first administrator from {@code ADMIN_EMAIL} / {@code ADMIN_PASSWORD} when no such user exists.
 * No default credentials are ever shipped; leave the variables empty to skip.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public AdminBootstrap(UserRepository users, UserProfileRepository profiles, RoleRepository roles, PasswordEncoder encoder,
                          @Value("${demarket.bootstrap.admin-email:}") String email,
                          @Value("${demarket.bootstrap.admin-password:}") String password) {
        this.users = users;
        this.profiles = profiles;
        this.roles = roles;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) return;
        String normalized = email.trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(normalized)) return;
        if (password.length() < 12) {
            log.error("ADMIN_PASSWORD must be at least 12 characters; admin was NOT created.");
            return;
        }
        Set<Role> adminRoles = new HashSet<>();
        adminRoles.add(roles.findByName("ADMIN").orElseThrow());
        adminRoles.add(roles.findByName("USER").orElseThrow());

        User u = new User();
        u.setEmail(normalized);
        u.setPasswordHash(encoder.encode(password));
        u.setAccountType(User.AccountType.INDIVIDUAL);
        u.setAccountStatus(User.AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setRoles(adminRoles);
        users.save(u);

        UserProfile p = new UserProfile();
        p.setUserId(u.getId());
        p.setFirstName("deMarket");
        p.setLastName("Administrator");
        p.setDisplayName("deMarket Admin");
        profiles.save(p);
        log.info("Bootstrap administrator created for {}", normalized);
    }
}
