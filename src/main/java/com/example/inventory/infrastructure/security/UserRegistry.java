package com.example.inventory.infrastructure.security;

import java.text.Normalizer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.inventory.infrastructure.audit.AuditRevisionListener;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

@Component("securityUserRegistry")
public class UserRegistry {

    private final AccountJpaEntityRepository accountRepository;

    public UserRegistry(AccountJpaEntityRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public UserDetailsService userDetailsService() {
        return username -> accountRepository.findByUsername(username)
                .map(this::toUserDetails)
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user: " + username));
    }

    public Optional<RegisteredUser> findByUsername(String username) {
        return accountRepository.findByUsername(username).map(this::toRegisteredUser);
    }

    /** Ignores case, look-alike characters and visible or invisible spaces. */
    private static boolean looksLikeBackgroundAuthor(String username) {
        String visible = Normalizer.normalize(username, Normalizer.Form.NFKC).replaceAll("[\\p{Z}\\p{C}]", "");
        return AuditRevisionListener.BACKGROUND_AUTHOR.equalsIgnoreCase(visible);
    }

    /** Also true for the name the audit trail uses for background jobs, so nobody can pose as one. */
    public boolean existsByUsernameOrEmail(String username, String email) {
        return looksLikeBackgroundAuthor(username)
                || accountRepository.existsByUsernameIgnoreCase(username)
                || accountRepository.existsByEmailIgnoreCase(email);
    }

    public RegisteredUser register(String username, String email, String rawPassword,
            PasswordEncoder passwordEncoder) {
        AccountJpaEntity account = accountRepository.save(new AccountJpaEntity(
                UUID.randomUUID().toString(),
                username,
                email,
                passwordEncoder.encode(rawPassword),
                List.of("CUSTOMER")));
        return toRegisteredUser(account);
    }

    private UserDetails toUserDetails(AccountJpaEntity account) {
        return org.springframework.security.core.userdetails.User
                .withUsername(account.getUsername())
                .password(account.getPasswordHash())
                .roles(account.getRoles().toArray(String[]::new))
                .build();
    }

    private RegisteredUser toRegisteredUser(AccountJpaEntity account) {
        return new RegisteredUser(account.getExternalId(), account.getUsername(), account.getEmail(),
                account.getPasswordHash(), account.getRoles());
    }

    public record RegisteredUser(String id, String username, String email, String password, List<String> roles) {
    }
}
