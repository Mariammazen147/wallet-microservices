package com.mariam.wallet.user.api;

import com.mariam.wallet.user.api.dto.UserResponse;
import com.mariam.wallet.user.domain.KycStatus;
import com.mariam.wallet.user.domain.User;
import com.mariam.wallet.user.domain.UserRepository;
import com.mariam.wallet.user.error.InvalidNationalIdException;
import com.mariam.wallet.user.error.UserNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository users;

    private UserService userService;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC);
        userService = new UserService(users, fixed);
    }

    @Test
    void validNationalIdMarksUserVerifiedAndKeepsOnlyLastFourDigits() {
        User user = new User("mariam@example.com", "Mariam", "hash");
        when(users.findById(1L)).thenReturn(Optional.of(user));

        UserResponse response = userService.verifyKyc(1L, "29901011234567");

        assertThat(response.kycStatus()).isEqualTo(KycStatus.VERIFIED);
        assertThat(user.getNationalIdLast4()).isEqualTo("4567");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "123",            // too short
            "19901011234567", // century digit must be 2 or 3
            "29913011234567", // month 13
            "29902301234567", // 30 February
            "32701011234567", // born in 2027, after the fixed "today"
            "29901019934567"  // governorate 99 does not exist
    })
    void invalidNationalIdsAreRejected(String nationalId) {
        assertThatThrownBy(() -> userService.validateEgyptianNationalId(nationalId))
                .isInstanceOf(InvalidNationalIdException.class);
    }

    @Test
    void unknownUserIsReported() {
        when(users.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUser(99L)).isInstanceOf(UserNotFoundException.class);
    }
}
