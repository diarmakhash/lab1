package org.narxoz.config;

import org.narxoz.domain.UsernameTaken;
import org.narxoz.persistence.UserJpa;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Registration. A new account is always a REQUESTER: there is no way to ask for another role here,
 * and the table CHECK allows only that value. The password is hashed before it is stored.
 */
@Service
public class AccountService {
    public static final String ROLE = "REQUESTER";

    private final UserJpa users;
    private final PasswordEncoder encoder;

    public AccountService(UserJpa users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    @Transactional
    public void register(String username, String rawPassword) {
        String hash = encoder.encode(rawPassword);
        try {
            users.insert(UUID.randomUUID(), username, hash, ROLE);
        } catch (DataIntegrityViolationException ex) {
            // SQLState 23505 on the UNIQUE username. Rethrow as a domain error, never swallow.
            throw new UsernameTaken(username);
        }
    }
}
