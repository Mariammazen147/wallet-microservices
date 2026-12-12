package com.mariam.wallet.user.api;

import com.mariam.wallet.user.api.dto.UserResponse;
import com.mariam.wallet.user.domain.KycStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
class UserControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserService userService;

    @Test
    void meUsesUserIdFromGatewayHeader() throws Exception {
        when(userService.getUser(7L)).thenReturn(
                new UserResponse(7L, "mariam@example.com", "Mariam", KycStatus.UNVERIFIED, Instant.now()));

        mvc.perform(get("/api/users/me").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("mariam@example.com"));
    }

    @Test
    void missingUserHeaderReturns401() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MISSING_HEADER"));
    }

    @Test
    void kycRejectsNonNumericId() throws Exception {
        mvc.perform(post("/api/users/me/kyc").header("X-User-Id", "7").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nationalId\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.nationalId").value("must be exactly 14 digits"));
    }
}
