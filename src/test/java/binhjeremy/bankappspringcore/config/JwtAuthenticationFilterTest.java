package binhjeremy.bankappspringcore.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private FilterChain filterChain;

    private jwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new jwtAuthenticationFilter();
        ReflectionTestUtils.setField(filter, "userDetailsService", userDetailsService);
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void continuesWithoutAuthorizationHeader() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), filterChain);

        verify(filterChain).doFilter(any(), any());
        verifyNoInteractions(jwtUtil, userDetailsService);
    }

    @Test
    void continuesWhenAuthorizationHeaderIsNotBearer() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic credentials");

        filter.doFilter(request, new MockHttpServletResponse(), filterChain);

        verify(filterChain).doFilter(any(), any());
        verifyNoInteractions(jwtUtil, userDetailsService);
    }

    @Test
    void authenticatesUserForValidBearerToken() throws Exception {
        UserDetails user = User.withUsername("sender").password("encoded").authorities("User").build();
        MockHttpServletRequest request = bearerRequest();
        when(jwtUtil.extractUsername("valid-token")).thenReturn("sender");
        when(userDetailsService.loadUserByUsername("sender")).thenReturn(user);
        when(jwtUtil.isTokenValid("valid-token", user)).thenReturn(true);

        filter.doFilter(request, new MockHttpServletResponse(), filterChain);

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("sender", SecurityContextHolder.getContext().getAuthentication().getName());
        verify(userDetailsService).loadUserByUsername("sender");
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    void doesNotAuthenticateWhenTokenIsInvalid() throws Exception {
        UserDetails user = User.withUsername("sender").password("encoded").authorities("User").build();
        when(jwtUtil.extractUsername("valid-token")).thenReturn("sender");
        when(userDetailsService.loadUserByUsername("sender")).thenReturn(user);
        when(jwtUtil.isTokenValid("valid-token", user)).thenReturn(false);

        filter.doFilter(bearerRequest(), new MockHttpServletResponse(), filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    void doesNotLoadUserWhenTokenHasNoUsername() throws Exception {
        when(jwtUtil.extractUsername("valid-token")).thenReturn(null);

        filter.doFilter(bearerRequest(), new MockHttpServletResponse(), filterChain);

        verifyNoInteractions(userDetailsService);
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    void doesNotReplaceExistingAuthentication() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("already-authenticated", null));
        when(jwtUtil.extractUsername("valid-token")).thenReturn("sender");

        filter.doFilter(bearerRequest(), new MockHttpServletResponse(), filterChain);

        assertEquals("already-authenticated", SecurityContextHolder.getContext().getAuthentication().getName());
        verifyNoInteractions(userDetailsService);
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    void continuesWhenTokenParsingFails() throws Exception {
        when(jwtUtil.extractUsername("invalid-token")).thenThrow(new IllegalArgumentException("Invalid token"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer invalid-token");

        filter.doFilter(request, new MockHttpServletResponse(), filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(filterChain).doFilter(any(), any());
    }

    private MockHttpServletRequest bearerRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer valid-token");
        return request;
    }
}
