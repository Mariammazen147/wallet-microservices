package com.mariam.wallet.user.api;

import com.mariam.wallet.user.api.dto.KycRequest;
import com.mariam.wallet.user.api.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The gateway validates the JWT and forwards the caller's id in the X-User-Id header.
 */
@RestController
@RequestMapping("/api/users")
@Tag(name = "Users", description = "Profile and KYC of the logged-in user")
public class UserController {

    public static final String USER_ID_HEADER = "X-User-Id";

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get the current user's profile")
    public UserResponse me(@RequestHeader(USER_ID_HEADER) Long userId) {
        return userService.getUser(userId);
    }

    @PostMapping("/me/kyc")
    @Operation(summary = "Submit a national ID to become KYC VERIFIED (log in again to refresh the token)")
    public UserResponse submitKyc(@RequestHeader(USER_ID_HEADER) Long userId, @Valid @RequestBody KycRequest request) {
        return userService.verifyKyc(userId, request.nationalId());
    }
}
