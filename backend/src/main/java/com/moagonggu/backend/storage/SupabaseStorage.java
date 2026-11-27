package com.moagonggu.backend.storage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Locale;

@Component
public class SupabaseStorage {
    private static final Logger logger=LoggerFactory.getLogger(SupabaseStorage.class);
    private final String base, secret, bucket;
    private final HttpClient client;
    @Autowired
    public SupabaseStorage(@Value("${SUPABASE_URL:}") String base, @Value("${SUPABASE_STORAGE_SECRET:}") String secret,
        @Value("${SUPABASE_STORAGE_BUCKET:group-buy-images}") String bucket) {
        this(base,secret,bucket,HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }
    SupabaseStorage(String base,String secret,String bucket,HttpClient client) {
        this.base=base.replaceAll("/$",""); this.secret=secret; this.bucket=bucket;
        this.client=client;
    }
    private HttpRequest.Builder request(String key) {
        if (!base.startsWith("https://") || secret.isBlank() || !bucket.matches("[a-zA-Z0-9_-]+") || !key.matches("[a-f0-9/-]+\\.(jpg|png|webp)")) {
            logger.error("Supabase Storage request rejected (error type: configuration_or_path_error)");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Image storage is not configured");
        }
        var request=HttpRequest.newBuilder(URI.create(base+"/storage/v1/object/"+bucket+"/"+key))
            .timeout(Duration.ofSeconds(30)).header("apikey",secret);
        if (!secret.startsWith("sb_secret_")) request.header("Authorization","Bearer "+secret);
        return request;
    }
    protected void send(HttpRequest request, boolean deleting) {
        HttpResponse<String> result;
        try {
            result=client.send(request,HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warn("Supabase Storage request failed (error type: interrupted)");
            throw unavailable("interrupted");
        } catch (IOException e) {
            String errorType=e instanceof HttpTimeoutException ? "timeout" : "network_error";
            logger.warn("Supabase Storage request failed (error type: {})",errorType);
            throw unavailable(errorType);
        }
        int status=result.statusCode();
        if (status/100!=2 && !(deleting && status==404)) {
            String errorType=storageErrorType(status,result.body());
            logger.warn("Supabase Storage request failed with HTTP status {} (error type: {})",status,errorType);
            throw unavailable(status,errorType);
        }
    }
    private static String storageErrorType(int status,String body) {
        if (status==401) return "authentication_failed";
        if (status==403) return "permission_denied";
        String normalized=body==null ? "" : body.toLowerCase(Locale.ROOT);
        if (status==400 && normalized.contains("already exists")) return "object_exists";
        if (status==400) return "invalid_request";
        if (status==413) return "storage_size_limit";
        return "storage_http_error";
    }
    private ResponseStatusException unavailable(String errorType) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Image storage request failed (error type: "+errorType+")");
    }
    private ResponseStatusException unavailable(int status,String errorType) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
            "Image storage request failed (HTTP status "+status+", error type: "+errorType+")");
    }
    public void upload(String key,byte[] bytes,String mime) { send(request(key).header("Content-Type",mime).header("x-upsert","false").POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build(),false); }
    public void delete(String key) { send(request(key).DELETE().build(),true); }
    public String publicUrl(String key) { request(key); return base+"/storage/v1/object/public/"+bucket+"/"+key; }
}
