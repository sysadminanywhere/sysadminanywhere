package com.sysadminanywhere.config;

import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class CustomErrorDecoderTest {
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void preservesAuthenticationWhenDirectoryDeniesAnOperation() throws Exception {
        var operator = new UsernamePasswordAuthenticationToken("operator", null);
        SecurityContextHolder.getContext().setAuthentication(operator);
        var request = new MockClientHttpRequest(HttpMethod.PUT,
                URI.create("http://directory/api/ldap/group-policies/target/link"));
        var denied = new MockClientHttpResponse(new byte[0], HttpStatus.FORBIDDEN);

        assertSame(denied, CustomErrorDecoder.errorInterceptor().intercept(request, new byte[0], (ignored, body) -> denied));
        assertSame(operator, SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void clearsAuthenticationWhenTheDownstreamSessionIsUnauthorized() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("operator", null));
        var request = new MockClientHttpRequest(HttpMethod.GET, URI.create("http://directory/api/ldap/group-policies"));
        var rejected = new MockClientHttpResponse(new byte[0], HttpStatus.UNAUTHORIZED);

        CustomErrorDecoder.errorInterceptor().intercept(request, new byte[0], (ignored, body) -> rejected);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
