package org.narxoz.security;

import org.narxoz.persistence.UserJpa;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Finds a registered account for login: "find the user, compare the hash". */
@Component
public class DbUserDetailsService implements UserDetailsService {
    private final UserJpa users;

    public DbUserDetailsService(UserJpa users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        return users.findByUsername(username)
                .map(u -> User.withUsername(u.username()).password(u.passwordHash()).roles(u.role()).build())
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }
}
