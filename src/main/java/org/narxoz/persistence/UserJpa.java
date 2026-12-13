package org.narxoz.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA repository for accounts. persist + flush sends the INSERT at once, so a duplicate
 * username fails inside the service method, where it becomes a domain error.
 */
@Repository
public class UserJpa {
    /** What the login needs: the name, the BCrypt hash and the role (no ROLE_ prefix). */
    public record StoredUser(String username, String passwordHash, String role) { }

    private final EntityManager em;

    public UserJpa(EntityManager em) {
        this.em = em;
    }

    public void insert(UUID id, String username, String passwordHash, String role) {
        em.persist(new UserEntity(id, username, passwordHash, role));
        em.flush();
    }

    public Optional<StoredUser> findByUsername(String username) {
        List<UserEntity> rows = em.createQuery("""
                select u from UserEntity u
                where u.username = :name
                """, UserEntity.class)
                .setParameter("name", username)
                .getResultList();
        return rows.stream().findFirst()
                .map(u -> new StoredUser(u.getUsername(), u.getPasswordHash(), u.getRole()));
    }

    public int count(String username) {
        Long n = em.createQuery("""
                select count(u) from UserEntity u
                where u.username = :name
                """, Long.class)
                .setParameter("name", username)
                .getSingleResult();
        return n.intValue();
    }
}
