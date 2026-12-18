package com.paylink.pending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.accounts.VerificationLevel;
import com.paylink.fraud.FraudCheckContext;
import com.paylink.fraud.FraudCheckResult;
import com.paylink.fraud.LimitPolicy;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Section 1 of docs/testing/PayLink_Test_Cases.md (Accounts and access: registration, login, JWT, RBAC).
 */
class AccountsAccessPendingTest {

    @Test
    @DisplayName("TC-01 | FR-1, AMB-03 | register a new customer with BASIC role and 0.00 wallet")
    void tc01_registerANewCustomer() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final MockMvc mvc = h.mockMvc();

            final String body = """
                    {"fullName":"Sara Ali","phone":"01012345678","email":"sara@paylink.local","password":"Password@1"}
                    """;
            final String resp = mvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                    .andExpect(jsonPath("$.user.verificationLevel").value("BASIC"))
                    .andReturn().getResponse().getContentAsString();

            final var node = h.objectMapper.readTree(resp);
            final String token = node.get("token").asText();
            final String userId = node.get("user").get("userId").asText();

            mvc.perform(get("/api/v1/wallets/" + userId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.availableBalance").value(0))
                    .andExpect(jsonPath("$.heldBalance").value(0));
        }
    }

    @Test
    @DisplayName("TC-02 | FR-1 | second registration with same phone is rejected and preserves single account")
    void tc02_registerTwiceWithTheSamePhone() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final MockMvc mvc = h.mockMvc();
            final String body = """
                    {"fullName":"Sara Ali","phone":"01012345678","password":"Password@1"}
                    """;
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated());

            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("DUPLICATE_ACCOUNT"));

            assertThat(h.users.values().stream()
                    .filter(u -> "01012345678".equals(u.getPhone())).count()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("FR-1 | registration rejects phones not matching 11 numeric digits starting with 01")
    void registerRejectsInvalidPhoneFormat() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final MockMvc mvc = h.mockMvc();
            for (final String badPhone : java.util.List.of("02012345678", "01012345", "010123456789", "0101234abcd")) {
                final String body = "{\"fullName\":\"Bad Phone\",\"phone\":\"" + badPhone
                        + "\",\"password\":\"Password@1\"}";
                mvc.perform(post("/api/v1/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
            }
        }
    }

    @Test
    @DisplayName("TC-03 | AMB-03 | login with correct password returns JWT accepted on protected endpoint")
    void tc03_loginWithTheCorrectPassword() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.createBasicCustomerWithBalance("01012345678", "Secret@2026", "0.00");
            final MockMvc mvc = h.mockMvc();

            final String loginResp = mvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phone\":\"01012345678\",\"password\":\"Secret@2026\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andReturn().getResponse().getContentAsString();
            final String token = h.objectMapper.readTree(loginResp).get("token").asText();

            mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.phone").value("01012345678"));
        }
    }

    @Test
    @DisplayName("TC-04 | AMB-03 | login with wrong password (differs by 1 char) returns 401 and no token")
    void tc04_loginWithAWrongPassword() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            h.createBasicCustomerWithBalance("01012345678", "Secret@2026", "0.00");
            final MockMvc mvc = h.mockMvc();

            mvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phone\":\"01012345678\",\"password\":\"Secret@2027\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.token").doesNotExist());
        }
    }

    @Test
    @DisplayName("TC-05 | AMB-03 | calling protected endpoint without a token returns 401 Unauthorized")
    void tc05_protectedEndpointWithoutAToken() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final MockMvc mvc = h.mockMvc();
            final var customer = h.createBasicCustomerWithBalance("01012345678", "Secret@2026", "100.00");

            mvc.perform(get("/api/v1/wallets/" + customer.getUserId()))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post("/api/payments/inquiries")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"biller_code\":\"ELECTROCO\",\"service_code\":\"ELECTRICITY\","
                                    + "\"customer_reference\":\"M1\",\"inputs\":{\"meterNumber\":\"M1\"}}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("TC-06 | FR-6, AMB-03 | Customer calling Admin endpoint returns 403 Forbidden and creates nothing")
    void tc06_customerCallsAnAdminEndpoint() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createVerifiedCustomerWithBalance("01012345678", "Pass@123", "500.00");
            final String token = h.tokenFor(customer);
            final MockMvc mvc = h.mockMvc();

            final String billerJson = """
                    {"code":"GASCO","name":"GasCo","protocol":"REST/JSON","active":true,
                     "services":[{"code":"GAS","name":"Gas","serviceType":"ELECTRICITY",
                     "minimumAmount":5.00,"maximumAmount":5000.00,"requiredInputFields":["meter"],"active":true}]}
                    """;
            mvc.perform(PayLinkTestHarness.authedPost("/api/admin/catalog/billers/GASCO", token, billerJson)
                            .with(req -> {
                                req.setMethod("PUT");
                                return req;
                            }))
                    .andExpect(status().isForbidden());

            assertThat(h.catalogService.find("GASCO")).isEmpty();
        }
    }

    @Test
    @DisplayName("TC-07 | FR-2, BR-01 | Admin upgrading customer Basic -> Verified raises daily limit to 30,000 EGP")
    void tc07_upgradeBasicToVerifiedRaisesThe() throws Exception {
        try (PayLinkTestHarness h = new PayLinkTestHarness()) {
            final var customer = h.createBasicCustomerWithBalance("01012345678", "Pass@123", "0.00");
            final var admin = h.createStaff("01000000001", "Pass@123", "ADMIN");
            final String adminToken = h.tokenFor(admin);
            final MockMvc mvc = h.mockMvc();

            final LimitPolicy policy = new LimitPolicy(h.limitConfigRef.get());
            assertThat(policy.check(VerificationLevel.BASIC, new BigDecimal("6000.00"), BigDecimal.ZERO).allowed())
                    .isFalse();

            mvc.perform(patch("/api/v1/accounts/" + customer.getUserId() + "/verify")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.verificationLevel").value("VERIFIED"));

            final var refreshed = h.accountService.getUser(customer.getUserId());
            assertThat(refreshed.getVerificationLevel()).isEqualTo("VERIFIED");
            assertThat(policy.check(
                    VerificationLevel.valueOf(refreshed.getVerificationLevel()),
                    new BigDecimal("6000.00"),
                    BigDecimal.ZERO).allowed()).isTrue();
        }
    }
}
