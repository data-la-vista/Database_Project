package com.alexu.dispatch.realtime;

import com.alexu.dispatch.auth.AuthenticatedUser;
import com.alexu.dispatch.auth.JwtHandshakeInterceptor;
import com.alexu.dispatch.auth.JwtService;
import com.alexu.dispatch.auth.Role;
import com.alexu.dispatch.config.DispatchProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class JwtHandshakeInterceptorTest {

    private JwtService jwtService;
    private JwtHandshakeInterceptor interceptor;
    private WebSocketHandler wsHandler;

    @BeforeEach
    void setUp() {
        DispatchProperties properties = new DispatchProperties();
        jwtService = new JwtService(properties);
        interceptor = new JwtHandshakeInterceptor(jwtService);
        wsHandler = mock(WebSocketHandler.class);
    }

    @Test
    void missingTokenReturnsFalseAndSetsUnauthorized() {
        MockHttpServletRequest servletReq = new MockHttpServletRequest("GET", "/ws");
        MockHttpServletResponse servletResp = new MockHttpServletResponse();
        ServerHttpRequest request = new ServletServerHttpRequest(servletReq);
        ServerHttpResponse response = new ServletServerHttpResponse(servletResp);
        Map<String, Object> attributes = new HashMap<>();

        boolean allowed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

        assertThat(allowed).isFalse();
        assertThat(servletResp.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(attributes).doesNotContainKey(JwtHandshakeInterceptor.ATTR_USER);
    }

    @Test
    void invalidTokenReturnsFalseAndSetsUnauthorized() {
        MockHttpServletRequest servletReq = new MockHttpServletRequest("GET", "/ws");
        servletReq.setQueryString("token=not.a.valid.jwt");
        MockHttpServletResponse servletResp = new MockHttpServletResponse();
        ServerHttpRequest request = new ServletServerHttpRequest(servletReq);
        ServerHttpResponse response = new ServletServerHttpResponse(servletResp);
        Map<String, Object> attributes = new HashMap<>();

        boolean allowed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

        assertThat(allowed).isFalse();
        assertThat(servletResp.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(attributes).doesNotContainKey(JwtHandshakeInterceptor.ATTR_USER);
    }

    @Test
    void validQueryTokenReturnsTrueAndStoresAuthenticatedUser() {
        String token = jwtService.generateToken(42L, "op42@ops.alexu.edu.eg", Role.OPERATOR);
        MockHttpServletRequest servletReq = new MockHttpServletRequest("GET", "/ws");
        servletReq.setQueryString("token=" + token);
        MockHttpServletResponse servletResp = new MockHttpServletResponse();
        ServerHttpRequest request = new ServletServerHttpRequest(servletReq);
        ServerHttpResponse response = new ServletServerHttpResponse(servletResp);
        Map<String, Object> attributes = new HashMap<>();

        boolean allowed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

        assertThat(allowed).isTrue();
        Object stored = attributes.get(JwtHandshakeInterceptor.ATTR_USER);
        assertThat(stored).isInstanceOf(AuthenticatedUser.class);

        AuthenticatedUser user = (AuthenticatedUser) stored;
        assertThat(user.userId()).isEqualTo(42L);
        assertThat(user.email()).isEqualTo("op42@ops.alexu.edu.eg");
        assertThat(user.role()).isEqualTo(Role.OPERATOR);
    }

    @Test
    void validBearerHeaderReturnsTrueAndStoresAuthenticatedUser() {
        String token = jwtService.generateToken(1L, "admin@alexu.edu.eg", Role.ADMIN);
        MockHttpServletRequest servletReq = new MockHttpServletRequest("GET", "/ws");
        servletReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse servletResp = new MockHttpServletResponse();
        ServerHttpRequest request = new ServletServerHttpRequest(servletReq);
        ServerHttpResponse response = new ServletServerHttpResponse(servletResp);
        Map<String, Object> attributes = new HashMap<>();

        boolean allowed = interceptor.beforeHandshake(request, response, wsHandler, attributes);

        assertThat(allowed).isTrue();
        Object stored = attributes.get(JwtHandshakeInterceptor.ATTR_USER);
        assertThat(stored).isInstanceOf(AuthenticatedUser.class);

        AuthenticatedUser user = (AuthenticatedUser) stored;
        assertThat(user.userId()).isEqualTo(1L);
        assertThat(user.email()).isEqualTo("admin@alexu.edu.eg");
        assertThat(user.role()).isEqualTo(Role.ADMIN);
    }
}
