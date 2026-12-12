package com.mariam.wallet.user.domain;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real Flyway migration against H2 (PostgreSQL mode) and checks the schema rules. */
@DataJpaTest
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository users;

    @Test
    void findsUserByEmailIgnoringCase() {
        users.saveAndFlush(new User("mariam@example.com", "Mariam", "hash"));

        assertThat(users.findByEmailIgnoreCase("MARIAM@example.com")).isPresent();
        assertThat(users.existsByEmailIgnoreCase("other@example.com")).isFalse();
    }

    @Test
    void databaseRejectsDuplicateEmail() {
        users.saveAndFlush(new User("dup@example.com", "A", "hash"));

        assertThatThrownBy(() -> users.saveAndFlush(new User("dup@example.com", "B", "hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
