package com.urbanlens.security;

import com.urbanlens.user.UserIdentityRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountDetailsService implements UserDetailsService {
    private final UserIdentityRepository users;

    public AccountDetailsService(UserIdentityRepository users) {
        this.users = users;
    }

    @Override
    public AccountDetails loadUserByUsername(String email) {
        return users.findActiveCredentials(UserIdentityRepository.normalizeEmail(email))
                .map(AccountDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("Account credentials unavailable"));
    }

    public static final class AccountDetails extends User {
        private final UUID userId;

        private AccountDetails(UserIdentityRepository.Credentials credentials) {
            super(credentials.email(), credentials.passwordHash(), List.of());
            this.userId = credentials.userId();
        }

        public UUID userId() {
            return userId;
        }
    }
}
