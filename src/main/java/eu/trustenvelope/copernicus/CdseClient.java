package eu.trustenvelope.copernicus;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;

/**
 * Minimal client for Copernicus Data Space Ecosystem (Sentinel Hub APIs on CDSE).
 * OAuth2 client-credentials; token cached until shortly before expiry.
 */
@Component
public class CdseClient {

    private final String clientId;
    private final String clientSecret;
    private final String tokenUrl;
    private final String baseUrl;
    private final RestClient http = RestClient.create();

    private String token;
    private Instant tokenExpiry = Instant.EPOCH;

    public CdseClient(@Value("${cdse.client-id}") String clientId,
                      @Value("${cdse.client-secret}") String clientSecret,
                      @Value("${cdse.token-url}") String tokenUrl,
                      @Value("${cdse.base-url}") String baseUrl) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
        this.tokenUrl = tokenUrl;
        this.baseUrl = baseUrl;
    }

    public boolean configured() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    @SuppressWarnings("unchecked")
    synchronized String accessToken() {
        if (!configured()) {
            throw new IllegalStateException("CDSE_CLIENT_ID / CDSE_CLIENT_SECRET not set (.env.local)");
        }
        if (token != null && Instant.now().isBefore(tokenExpiry)) {
            return token;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        Map<String, Object> resp = http.post().uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        if (resp == null || resp.get("access_token") == null) {
            throw new IllegalStateException("CDSE token endpoint returned no access_token");
        }
        token = (String) resp.get("access_token");
        long expiresIn = resp.get("expires_in") instanceof Number n ? n.longValue() : 300;
        tokenExpiry = Instant.now().plusSeconds(Math.max(30, expiresIn - 30));
        return token;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> catalogSearch(Map<String, Object> body) {
        return http.post().uri(baseUrl + "/api/v1/catalog/1.0.0/search")
                .headers(h -> h.setBearerAuth(accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);
    }

    public byte[] process(Map<String, Object> body) {
        return http.post().uri(baseUrl + "/api/v1/process")
                .headers(h -> h.setBearerAuth(accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.IMAGE_PNG)
                .body(body)
                .retrieve()
                .body(byte[].class);
    }
}
