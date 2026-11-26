package com.nexora.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.enums.RoleCode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class AuthenticationFlowTest extends AbstractApiTest {

    @Test
    void loginReturnsTokenRolesAndHttpOnlySessionCookie() {
        MvcResult result = login(accounts.get(RoleCode.SALESMAN), PASSWORD);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(result).get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(body(result).get("user").get("roles").get(0).asText()).isEqualTo("SALESMAN");
        String cookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(cookie).contains("NEXORA_SESSION=").contains("HttpOnly").contains("SameSite=Strict");
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSameMessage() {
        MvcResult wrongPassword = login(accounts.get(RoleCode.ADMIN), "Wrong-Pass-2026");
        MvcResult unknownUser = login("no-such-user-" + unique("x"), "Wrong-Pass-2026");

        assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknownUser.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(wrongPassword).get("detail").asText()).isEqualTo("Invalid username or password.");
        assertThat(body(unknownUser).get("detail").asText()).isEqualTo("Invalid username or password.");
    }

    @Test
    void publicRegistrationCreatesAnInactiveAccountWithoutRoles() {
        String username = unique("reg");
        // The body names ADMIN. The server must ignore that field.
        MvcResult result = call(null, HttpMethod.POST, "/api/auth/register", Map.of(
                "username", username, "email", username + "@test.local", "fullName", "Applicant",
                "password", PASSWORD, "roles", java.util.List.of("ADMIN")));

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        var account = userRepository.findByUsername(username).orElseThrow();
        assertThat(account.isActive()).isFalse();
        assertThat(account.getRoles()).isEmpty();

        MvcResult attempt = login(username, PASSWORD);
        assertThat(attempt.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void registrationRejectsWeakPasswordsAndDuplicateUsernames() {
        String username = unique("dup");
        Map<String, Object> weak = Map.of("username", username, "email", username + "@test.local",
                "fullName", "Weak", "password", "short");
        assertThat(status(null, HttpMethod.POST, "/api/auth/register", weak)).isEqualTo(400);

        Map<String, Object> valid = Map.of("username", username, "email", username + "@test.local",
                "fullName", "First", "password", PASSWORD);
        assertThat(status(null, HttpMethod.POST, "/api/auth/register", valid)).isEqualTo(201);
        Map<String, Object> duplicate = Map.of("username", username, "email", "other-" + username + "@test.local",
                "fullName", "Second", "password", PASSWORD);
        assertThat(status(null, HttpMethod.POST, "/api/auth/register", duplicate)).isEqualTo(409);
    }

    @Test
    void administratorApprovalActivatesTheAccountWithTheChosenRole() {
        String username = unique("apr");
        status(null, HttpMethod.POST, "/api/auth/register", Map.of("username", username,
                "email", username + "@test.local", "fullName", "Applicant", "password", PASSWORD));
        Long id = userId(username);

        int update = status(token(RoleCode.ADMIN), HttpMethod.PUT, "/api/users/" + id, Map.of(
                "fullName", "Applicant", "email", username + "@test.local", "roles", java.util.List.of("AUDITOR"),
                "active", true));
        assertThat(update).isEqualTo(200);

        MvcResult login = login(username, PASSWORD);
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(login).get("user").get("roles").get(0).asText()).isEqualTo("AUDITOR");
    }

    @Test
    void repeatedFailuresLockTheAccountEvenForTheCorrectPassword() {
        String username = newAccount(RoleCode.SALESMAN);
        for (int i = 0; i < 5; i++) {
            assertThat(login(username, "Wrong-Pass-2026").getResponse().getStatus()).isEqualTo(401);
        }
        assertThat(login(username, PASSWORD).getResponse().getStatus()).isEqualTo(423);
    }

    @Test
    void meAcceptsOnlyValidUnexpiredTokens() {
        String valid = token(RoleCode.OWNER);
        assertThat(status(valid, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(200);
        assertThat(status(null, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);
        assertThat(status("not-a-jwt", HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);

        char last = valid.charAt(valid.length() - 1);
        String tampered = valid.substring(0, valid.length() - 1) + (last == 'a' ? 'b' : 'a');
        assertThat(status(tampered, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);

        String expired = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(accounts.get(RoleCode.OWNER))
                .claim("tv", 0)
                .issuedAt(Date.from(Instant.now().minus(2, ChronoUnit.HOURS)))
                .expiration(Date.from(Instant.now().minus(1, ChronoUnit.HOURS)))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThat(status(expired, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);
    }

    @Test
    void logoutRevokesTheCurrentToken() {
        String username = newAccount(RoleCode.SALESMAN);
        String token = tokenFor(username);
        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(200);

        assertThat(status(token, HttpMethod.POST, "/api/auth/logout", null)).isEqualTo(204);
        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);
    }

    @Test
    void cookieSessionRequiresCsrfHeaderForStateChangingRequests() throws Exception {
        String username = newAccount(RoleCode.SALESMAN);
        String token = tokenFor(username);

        // Cookie alone works for reads.
        var read = MockMvcRequestBuilders.get("/api/auth/me").cookie(new Cookie("NEXORA_SESSION", token));
        assertThat(send(read).getResponse().getStatus()).isEqualTo(200);

        // A state-changing request with the cookie but without X-Requested-With is refused.
        var forged = MockMvcRequestBuilders.post("/api/auth/logout").cookie(new Cookie("NEXORA_SESSION", token));
        assertThat(send(forged).getResponse().getStatus()).isEqualTo(403);
        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(200);

        // The same request with the header is accepted.
        var genuine = MockMvcRequestBuilders.post("/api/auth/logout")
                .cookie(new Cookie("NEXORA_SESSION", token))
                .header("X-Requested-With", "XMLHttpRequest");
        assertThat(send(genuine).getResponse().getStatus()).isEqualTo(204);
    }

    @Test
    void changingPasswordRequiresTheCurrentPasswordAndEndsExistingSessions() {
        String username = newAccount(RoleCode.AUDITOR);
        String token = tokenFor(username);
        String newPassword = "Another-Pass-2027";

        assertThat(status(token, HttpMethod.POST, "/api/auth/change-password", Map.of(
                "currentPassword", "Wrong-Pass-2026", "newPassword", newPassword))).isEqualTo(422);

        assertThat(status(token, HttpMethod.POST, "/api/auth/change-password", Map.of(
                "currentPassword", PASSWORD, "newPassword", newPassword))).isEqualTo(204);

        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);
        assertThat(login(username, PASSWORD).getResponse().getStatus()).isEqualTo(401);
        assertThat(login(username, newPassword).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void deactivatedAccountLosesAccessImmediately() {
        String username = newAccount(RoleCode.SALESMAN);
        String token = tokenFor(username);
        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(200);

        Long id = userId(username);
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.PUT, "/api/users/" + id, Map.of(
                "fullName", "Test", "email", username + "@test.local",
                "roles", java.util.List.of("SALESMAN"), "active", false))).isEqualTo(200);

        assertThat(status(token, HttpMethod.GET, "/api/auth/me", null)).isEqualTo(401);
    }

    @Test
    void roleChangeTakesEffectWithoutSigningIn() {
        String username = newAccount(RoleCode.SALESMAN);
        String token = tokenFor(username);
        assertThat(status(token, HttpMethod.POST, "/api/customers", customerBody())).isEqualTo(201);

        Long id = userId(username);
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.PUT, "/api/users/" + id, Map.of(
                "fullName", "Test", "email", username + "@test.local",
                "roles", java.util.List.of("AUDITOR"), "active", true))).isEqualTo(200);

        assertThat(status(token, HttpMethod.POST, "/api/customers", customerBody())).isEqualTo(403);
        assertThat(status(token, HttpMethod.GET, "/api/customers", null)).isEqualTo(200);
    }

    @Test
    void administratorCannotRemoveTheirOwnAdministratorAccess() {
        Long selfId = userId(accounts.get(RoleCode.ADMIN));
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.PUT, "/api/users/" + selfId, Map.of(
                "fullName", "Admin", "email", accounts.get(RoleCode.ADMIN) + "@test.local",
                "roles", java.util.List.of("SALESMAN"), "active", true))).isEqualTo(422);
        assertThat(status(token(RoleCode.ADMIN), HttpMethod.PUT, "/api/users/" + selfId, Map.of(
                "fullName", "Admin", "email", accounts.get(RoleCode.ADMIN) + "@test.local",
                "roles", java.util.List.of("ADMIN"), "active", false))).isEqualTo(422);
    }

    @Test
    void healthIsPublicAndBusinessDataIsNot() {
        assertThat(status(null, HttpMethod.GET, "/api/health", null)).isEqualTo(200);
        assertThat(status(null, HttpMethod.GET, "/api/products", null)).isEqualTo(401);
        assertThat(status(null, HttpMethod.GET, "/api/sales-orders", null)).isEqualTo(401);
        assertThat(status(null, HttpMethod.GET, "/api/invoices", null)).isEqualTo(401);
    }
}
