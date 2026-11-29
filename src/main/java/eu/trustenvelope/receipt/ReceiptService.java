package eu.trustenvelope.receipt;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import eu.trustenvelope.model.Models.EvaluationRequest;
import eu.trustenvelope.model.Models.EvaluationResult;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Ed25519-signed decision receipts (audit trail for NIS2 incident reporting).
 * Uses a DEVELOPMENT key stored in .runtime/ - not hardware-attested.
 */
@Service
public class ReceiptService {

    private static final Path KEY_PATH = Path.of(".runtime", "demo_ed25519_private.der");

    private final ObjectMapper canonical = JsonMapper.builder()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
            .build();

    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public ReceiptService() throws GeneralSecurityException, IOException {
        KeyFactory kf = KeyFactory.getInstance("Ed25519");
        if (Files.exists(KEY_PATH)) {
            privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(KEY_PATH)));
            publicKey = derivePublic(kf);
        } else {
            KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            privateKey = kp.getPrivate();
            publicKey = kp.getPublic();
            Files.createDirectories(KEY_PATH.getParent());
            Files.write(KEY_PATH, privateKey.getEncoded());
            Files.write(KEY_PATH.resolveSibling("demo_ed25519_public.der"), publicKey.getEncoded());
        }
    }

    private PublicKey derivePublic(KeyFactory kf) throws GeneralSecurityException, IOException {
        Path pub = KEY_PATH.resolveSibling("demo_ed25519_public.der");
        return kf.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(pub)));
    }

    public Map<String, Object> sign(EvaluationRequest request, EvaluationResult result) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Map<String, Object> claims = new TreeMap<>();
        claims.put("schema", "trustenvelope-receipt-v1");
        claims.put("receipt_id", UUID.randomUUID().toString());
        claims.put("request_id", request.requestId());
        claims.put("vessel_imo", request.vessel().imo());
        claims.put("berth", request.berth().id());
        claims.put("operation", "RELEASE_CARGO");
        claims.put("gate", result.gate().name());
        claims.put("reason_codes", result.reasonCodes());
        claims.put("osnma_status", request.osnma() == null ? "ABSENT" : request.osnma().status().name());
        // stored as string: JS JSON.stringify(7830.0) -> "7830" would otherwise break the signature
        claims.put("sar_delta_m", result.sarDeltaM() == null ? "none" : String.valueOf(result.sarDeltaM()));
        claims.put("evidence_sha256", sha256Hex(canonicalBytes(request)));
        claims.put("issued_at", now.toString());
        claims.put("expires_at", now.plus(5, ChronoUnit.MINUTES).toString());
        claims.put("signing_environment", "DEVELOPMENT_KEY_NOT_HARDWARE_ATTESTED");

        try {
            Signature s = Signature.getInstance("Ed25519");
            s.initSign(privateKey);
            s.update(canonicalBytes(claims));
            Map<String, Object> receipt = new LinkedHashMap<>();
            receipt.put("claims", claims);
            receipt.put("signature_b64", Base64.getEncoder().encodeToString(s.sign()));
            return receipt;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signing failed", e);
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> verify(Map<String, Object> receipt) {
        try {
            Object c = receipt.get("claims");
            Object sig = receipt.get("signature_b64");
            if (!(c instanceof Map) || !(sig instanceof String)) {
                return result(false, "INVALID_RECEIPT_FORMAT");
            }
            Map<String, Object> claims = new TreeMap<>((Map<String, Object>) c);
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(publicKey);
            s.update(canonicalBytes(claims));
            if (!s.verify(Base64.getDecoder().decode((String) sig))) {
                return result(false, "SIGNATURE_INVALID");
            }
            Instant exp = Instant.parse(String.valueOf(claims.get("expires_at")));
            if (Instant.now().isAfter(exp)) {
                return result(false, "RECEIPT_EXPIRED");
            }
            return result(true, "SIGNATURE_AND_EXPIRY_VALID");
        } catch (Exception e) {
            return result(false, "SIGNATURE_INVALID");
        }
    }

    public String publicKeyBase64() {
        byte[] x509 = publicKey.getEncoded();
        byte[] raw = Arrays.copyOfRange(x509, x509.length - 32, x509.length);
        return Base64.getEncoder().encodeToString(raw);
    }

    private static Map<String, Object> result(boolean ok, String reason) {
        return Map.of("verified", ok, "reason", reason);
    }

    private byte[] canonicalBytes(Object value) {
        try {
            // round-trip through a Map so records and parsed JSON serialize identically
            Object normalized = canonical.convertValue(value, Object.class);
            return canonical.writeValueAsString(normalized).getBytes(StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
