package org.narxoz.config;

import org.junit.jupiter.api.Test;
import org.narxoz.domain.UsernameTaken;
import org.narxoz.persistence.UserJpa;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** No Spring, no database: an in-memory table subclass, like FakeTable in RequestServiceTest. */
class AccountServiceTest {

    static class FakeUsers extends UserJpa {
        final List<String[]> rows = new ArrayList<>(); // username, hash, role

        FakeUsers() {
            super(null);
        }

        @Override
        public void insert(UUID id, String username, String passwordHash, String role) {
            if (rows.stream().anyMatch(r -> r[0].equals(username))) {
                throw new DataIntegrityViolationException("duplicate key value violates unique constraint");
            }
            rows.add(new String[]{username, passwordHash, role});
        }
    }

    private final FakeUsers users = new FakeUsers();
    private final PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private final AccountService service = new AccountService(users, encoder);

    @Test
    void storesOnlyAHashAndTheRequesterRole() {
        service.register("madina", "long-enough-pw");

        String[] row = users.rows.get(0);
        assertEquals("madina", row[0]);
        assertNotEquals("long-enough-pw", row[1]);
        assertTrue(encoder.matches("long-enough-pw", row[1]));
        assertEquals("REQUESTER", row[2]);
    }

    @Test
    void secondRegisterOfTheSameNameThrowsAndLeavesTheFirstRow() {
        service.register("madina", "long-enough-pw");

        assertThrows(UsernameTaken.class, () -> service.register("madina", "another-password"));

        assertEquals(1, users.rows.size());
        assertTrue(encoder.matches("long-enough-pw", users.rows.get(0)[1]));
    }
}
