package binhjeremy.bankappspringcore.config;

import binhjeremy.bankappspringcore.models.Account;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtUtilTest {
    private static final String SECRET = "a-test-secret-key-that-is-at-least-thirty-two-bytes";

    private final JwtUtil jwtUtil = new JwtUtil();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(jwtUtil, "secret_key", SECRET);
        jwtUtil.init();
    }

    @Test
    void generatedTokenCanBeExtractedAndValidated() {
        UserDetails user = User.withUsername("test-user").password("password").authorities("User").build();
        String token = jwtUtil.generateToken("test-user");

        assertEquals("test-user", jwtUtil.extractUsername(token));
        assertTrue(jwtUtil.isTokenValid(token, user));
    }

    @Test
    void tokenForAnotherUsernameIsInvalid() {
        UserDetails user = User.withUsername("other-user").password("password").authorities("User").build();
        String token = jwtUtil.generateToken("test-user");

        assertFalse(jwtUtil.isTokenValid(token, user));
    }

    @Test
    void expiredTokenIsInvalid() {
        Date now = new Date();
        String token = Jwts.builder()
                .subject("test-user")
                .issuedAt(new Date(now.getTime() - 2_000))
                .expiration(new Date(now.getTime() - 1_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        UserDetails user = User.withUsername("test-user").password("password").authorities("User").build();

        assertFalse(jwtUtil.isTokenValid(token, user));
    }

    @Test
    void tokenIsValidOnlyForTheAccountsCurrentTokenVersion() {
        String token = jwtUtil.generateToken("alice", 2);

        assertTrue(jwtUtil.isTokenValid(token, account("alice", 2)));
        // Version bumped by a password change or "log out everywhere": the old token is revoked.
        assertFalse(jwtUtil.isTokenValid(token, account("alice", 3)));
    }

    @Test
    void tokenWithoutVersionClaimCountsAsVersionZero() {
        // Shape of tokens issued before token versioning existed.
        String legacyToken = Jwts.builder()
                .subject("alice")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertTrue(jwtUtil.isTokenValid(legacyToken, account("alice", 0)));
        assertFalse(jwtUtil.isTokenValid(legacyToken, account("alice", 1)));
    }

    private Account account(String username, int tokenVersion) {
        Account account = new Account();
        account.setUsername(username);
        account.setTokenVersion(tokenVersion);
        return account;
    }
}
