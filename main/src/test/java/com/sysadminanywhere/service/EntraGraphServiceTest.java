package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class EntraGraphServiceTest {
    @Test
    void detailsReadOnlyBasicAttributesForTheSelectedUser() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var id = "00000000-0000-4000-8000-000000000001";
        server.expect(requestTo("https://graph.microsoft.com/v1.0/users/" + id
                        + "?$select=id,displayName,userPrincipalName,mail,givenName,surname"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .andRespond(withSuccess().body("""
                        {"id":"%s","displayName":"Alex","mail":null,"givenName":"Alex","other":"excluded"}
                        """.formatted(id)));
        var result = EntraGraphService.readDetails(builder.build(), new ObjectMapper(), "token", false, id);
        assertEquals(java.util.Set.of("id", "displayName", "givenName"), result.keySet());
        assertEquals(List.of("Alex"), result.get("displayName"));
        server.verify();
    }

    @Test
    void groupCardRejectsMismatchedResponseAndInvalidIdentifier() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var id = "00000000-0000-4000-8000-000000000002";
        server.expect(requestTo("https://graph.microsoft.com/v1.0/groups/" + id
                        + "?$select=id,displayName,mail,description"))
                .andRespond(withSuccess().body("""
                        {"id":"other","description":"wrong group"}
                        """));
        var client = builder.build();
        assertThrows(RestClientException.class,
                () -> EntraGraphService.readDetails(client, new ObjectMapper(), "token", true, "../users"));
        assertThrows(RestClientException.class,
                () -> EntraGraphService.readDetails(client, new ObjectMapper(), "token", true, id));
        server.verify();
    }

    @Test
    void retriesTheSameContinuationOnceAfterThrottling() {
        var uri = URI.create("https://graph.microsoft.com/v1.0/users?$skiptoken=next%2Bpage");
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(uri)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "0"));
        server.expect(requestTo(uri)).andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token"))
                .andRespond(withSuccess().body("{\"value\":[]}"));

        assertEquals("{\"value\":[]}", EntraGraphService.readBody(builder.build(), uri, "token"));
        server.verify();
    }

    @Test
    void surfacesRepeatedThrottling() {
        var uri = URI.create("https://graph.microsoft.com/v1.0/groups");
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var throttled = withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "0");
        server.expect(requestTo(uri)).andRespond(throttled);
        server.expect(requestTo(uri)).andRespond(throttled);

        assertThrows(HttpClientErrorException.TooManyRequests.class,
                () -> EntraGraphService.readBody(builder.build(), uri, "token"));
        server.verify();
    }

    @Test
    void doesNotRetryBeforeTheServerAllowsIt() {
        var uri = URI.create("https://graph.microsoft.com/v1.0/groups");
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(uri))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "30"));

        assertThrows(HttpClientErrorException.TooManyRequests.class,
                () -> EntraGraphService.readBody(builder.build(), uri, "token"));
        server.verify();
    }

    @Test
    void continuationCanOnlyTargetTheOriginalMicrosoftGraphCollection() {
        assertDoesNotThrow(() -> EntraGraphService.validateGraphUri("/users",
                URI.create("https://graph.microsoft.com/v1.0/users?$skiptoken=next%2Bpage")));

        for (String invalid : List.of(
                "http://graph.microsoft.com/v1.0/users",
                "https://different.example/v1.0/users",
                "https://graph.microsoft.com:8443/v1.0/users",
                "https://graph.microsoft.com/v1.0/groups",
                "https://person@graph.microsoft.com/v1.0/users",
                "https://graph.microsoft.com/v1.0/users#other"
        )) {
            assertThrows(IllegalArgumentException.class,
                    () -> EntraGraphService.validateGraphUri("/users", URI.create(invalid)));
        }
    }
}
