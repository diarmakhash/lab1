package org.narxoz.domain;

/**
 * An account with this username already exists.
 * Unchecked on purpose: when it leaves a @Transactional method, Spring rolls back.
 */
public class UsernameTaken extends RuntimeException {
    public UsernameTaken(String username) {
        super("username already taken: " + username);
    }
}
