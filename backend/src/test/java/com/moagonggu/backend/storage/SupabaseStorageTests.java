package com.moagonggu.backend.storage;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SupabaseStorageTests {
    private static final String KEY="01234567-89ab-cdef-0123-456789abcdef/01234567-89ab-cdef-0123-456789abcdef.png";

    @SuppressWarnings("unchecked")
    private HttpClient clientReturning(int status,String body) throws Exception {
        HttpClient client=mock(HttpClient.class);
        HttpResponse<String> response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        doReturn(response).when(client).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
        return client;
    }

    @Test void sbSecretUsesApikeyHeaderWithoutTreatingTheKeyAsABearerToken() throws Exception {
        HttpClient client=clientReturning(200,"");
        SupabaseStorage storage=new SupabaseStorage("https://storage.example.test","sb_secret_TEST_ONLY","group-buy-images",client);
        storage.upload(KEY,new byte[]{1},"image/png");

        var request=org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(request.capture(),any(HttpResponse.BodyHandler.class));
        assertEquals("sb_secret_TEST_ONLY",request.getValue().headers().firstValue("apikey").orElseThrow());
        assertTrue(request.getValue().headers().firstValue("Authorization").isEmpty());
        assertEquals("POST",request.getValue().method());
        assertEquals("false",request.getValue().headers().firstValue("x-upsert").orElseThrow());
    }

    @Test void legacyServiceRoleStillUsesBothApiKeyAndBearerHeaders() throws Exception {
        HttpClient client=clientReturning(200,"");
        SupabaseStorage storage=new SupabaseStorage("https://storage.example.test","TEST_ONLY_LEGACY_ROLE","group-buy-images",client);
        storage.upload(KEY,new byte[]{1},"image/png");

        var request=org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(request.capture(),any(HttpResponse.BodyHandler.class));
        assertEquals("TEST_ONLY_LEGACY_ROLE",request.getValue().headers().firstValue("apikey").orElseThrow());
        assertEquals("Bearer TEST_ONLY_LEGACY_ROLE",request.getValue().headers().firstValue("Authorization").orElseThrow());
    }

    @Test void upstreamFailuresKeepStatusAndSafeErrorCategoryWithoutReturningBody() throws Exception {
        for (var failure : new Object[][]{
            {401,"authentication_failed","secret-shaped response content"},
            {403,"permission_denied","row-level security policy denied"},
            {400,"object_exists","Asset already exists"},
            {500,"storage_http_error","internal response detail"},
        }) {
            SupabaseStorage storage=new SupabaseStorage("https://storage.example.test","sb_secret_TEST_ONLY","group-buy-images",
                clientReturning((int)failure[0],(String)failure[2]));
            ResponseStatusException error=assertThrows(ResponseStatusException.class,
                () -> storage.upload(KEY,new byte[]{1},"image/png"));
            assertEquals(HttpStatus.BAD_GATEWAY,error.getStatusCode());
            assertTrue(error.getReason().contains("HTTP status "+failure[0]));
            assertTrue(error.getReason().contains("error type: "+failure[1]));
            assertFalse(error.getReason().contains((String)failure[2]));
        }
    }

    @Test void deleteTreatsMissingObjectsAsSuccessfulCleanup() throws Exception {
        SupabaseStorage storage=new SupabaseStorage("https://storage.example.test","sb_secret_TEST_ONLY","group-buy-images",
            clientReturning(404,""));
        assertDoesNotThrow(() -> storage.delete(KEY));
    }
}
