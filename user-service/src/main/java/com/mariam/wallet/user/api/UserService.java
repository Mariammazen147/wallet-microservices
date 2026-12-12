package com.mariam.wallet.user.api;

import com.mariam.wallet.user.api.dto.UserResponse;
import com.mariam.wallet.user.domain.User;
import com.mariam.wallet.user.domain.UserRepository;
import com.mariam.wallet.user.error.InvalidNationalIdException;
import com.mariam.wallet.user.error.UserNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;

@Service
public class UserService {

    private final UserRepository users;
    private final Clock clock;

    public UserService(UserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(Long userId) {
        return UserResponse.from(findUser(userId));
    }

    /**
     * KYC stub: a real wallet would call an identity provider. Here we validate the
     * structure of an Egyptian national ID (century digit + birth date + governorate code)
     * and mark the user as VERIFIED. The new status is included in the next JWT the user gets.
     */
    @Transactional
    public UserResponse verifyKyc(Long userId, String nationalId) {
        User user = findUser(userId);
        validateEgyptianNationalId(nationalId);
        user.markKycVerified(nationalId);
        return UserResponse.from(user);
    }

    void validateEgyptianNationalId(String id) {
        if (id == null || !id.matches("\\d{14}")) {
            throw new InvalidNationalIdException("National ID must be exactly 14 digits");
        }
        int centuryDigit = id.charAt(0) - '0';
        if (centuryDigit != 2 && centuryDigit != 3) {
            throw new InvalidNationalIdException("National ID must start with 2 or 3");
        }
        int year = (centuryDigit == 2 ? 1900 : 2000) + Integer.parseInt(id.substring(1, 3));
        LocalDate birthDate;
        try {
            birthDate = LocalDate.of(year, Integer.parseInt(id.substring(3, 5)), Integer.parseInt(id.substring(5, 7)));
        } catch (DateTimeException e) {
            throw new InvalidNationalIdException("National ID contains an invalid birth date");
        }
        if (birthDate.isAfter(LocalDate.now(clock))) {
            throw new InvalidNationalIdException("National ID birth date is in the future");
        }
        int governorate = Integer.parseInt(id.substring(7, 9));
        if (!((governorate >= 1 && governorate <= 35) || governorate == 88)) {
            throw new InvalidNationalIdException("National ID has an unknown governorate code");
        }
    }

    private User findUser(Long userId) {
        return users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
    }
}
