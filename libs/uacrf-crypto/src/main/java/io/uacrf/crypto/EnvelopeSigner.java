package io.uacrf.crypto;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

/**
 * RS256 JWS signer and verifier for UACRF delegation tokens, Bounded Recovery Authorizations,
 * and sealed Resilience Decision Envelopes (P1, P3).
 */
public final class EnvelopeSigner {

    private static final String PEM_PRIVATE_BEGIN = "-----BEGIN " + "PRIVATE KEY-----";
    private static final String PEM_PRIVATE_END = "-----END " + "PRIVATE KEY-----";

    private final RSAKey signingKey;
    private final Clock clock;

    public EnvelopeSigner(RSAKey signingKey, Clock clock) {
        this.signingKey = signingKey;
        this.clock = clock;
    }

    public static RSAKey generateEphemeralRsaKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed to generate RSA key", e);
        }
    }

    /**
     * Resolves a persistent RSA JWK signing key from explicit inline PKCS#8 PEM or file path,
     * auto-generating and persisting cleanly to {@code autoPersistPath} in dev/local modes when unset,
     * and failing closed when {@code requirePersistent} is enabled without external key custody.
     */
    public static RSAKey loadOrGeneratePersistentRsaKey(
            String keyId, String pemOrFile, String autoPersistPath, boolean fipsMode, boolean requirePersistent) {
        RSAKey resolved = null;
        if (pemOrFile != null && !pemOrFile.isBlank()) {
            String trimmed = pemOrFile.trim();
            if (trimmed.startsWith("-----BEGIN")) {
                resolved = parsePkcs8Pem(keyId, trimmed);
            } else {
                try {
                    resolved = parsePkcs8Pem(keyId, Files.readString(Path.of(trimmed), StandardCharsets.UTF_8));
                } catch (IOException ex) {
                    throw new IllegalStateException("Failed to read signing key file [" + trimmed + "] for [" + keyId + "]", ex);
                }
            }
        } else if (autoPersistPath != null && !autoPersistPath.isBlank()) {
            Path path = Path.of(autoPersistPath.trim());
            if (Files.isRegularFile(path)) {
                try {
                    resolved = parsePkcs8Pem(keyId, Files.readString(path, StandardCharsets.UTF_8));
                } catch (IOException ex) {
                    throw new IllegalStateException("Failed to load persisted signing key [" + path + "] for [" + keyId + "]", ex);
                }
            } else if (!requirePersistent) {
                resolved = FipsCryptoProfile.generateKey(keyId, fipsMode);
                persistPkcs8Pem(path, exportPkcs8Pem(resolved));
            }
        }

        if (resolved == null) {
            if (requirePersistent) {
                throw new IllegalStateException(
                        "Persistent RSA signing key required for [" + keyId + "] (requirePersistent=true), "
                                + "but neither signing-key-pem nor signing-key-path was configured.");
            }
            resolved = FipsCryptoProfile.generateKey(keyId, fipsMode);
        }
        FipsCryptoProfile.assertKeyCompliant(resolved, fipsMode);
        return resolved;
    }

    public static RSAKey parsePkcs8Pem(String keyId, String pemContent) {
        try {
            String body = pemContent
                    .replace(PEM_PRIVATE_BEGIN, "")
                    .replace(PEM_PRIVATE_END, "")
                    .replaceAll("\\s+", "");
            byte[] der = Base64.getDecoder().decode(body);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey priv = (RSAPrivateCrtKey) kf.generatePrivate(new PKCS8EncodedKeySpec(der));
            RSAPublicKey pub = (RSAPublicKey) kf.generatePublic(new RSAPublicKeySpec(priv.getModulus(), priv.getPublicExponent()));
            return new RSAKey.Builder(pub).privateKey(priv).keyID(keyId).build();
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid PKCS#8 RSA PEM private key for [" + keyId + "]", ex);
        }
    }

    public static String exportPkcs8Pem(RSAKey key) {
        try {
            byte[] encoded = key.toRSAPrivateKey().getEncoded();
            String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(encoded);
            return PEM_PRIVATE_BEGIN + "\n" + base64 + "\n" + PEM_PRIVATE_END + "\n";
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to export RSA key to PKCS#8 PEM", ex);
        }
    }

    private static void persistPkcs8Pem(Path path, String pem) {
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, pem, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
                // Windows / non-POSIX filesystems
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist signing key to [" + path + "]", ex);
        }
    }

    public String sign(String issuer, String audience, String subject, String nonce,
                       Instant expiresAt, Map<String, Object> customClaims) {
        try {
            Instant now = clock.instant();
            JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .audience(audience)
                    .subject(subject)
                    .jwtID(nonce)
                    .issueTime(Date.from(now))
                    .notBeforeTime(Date.from(now))
                    .expirationTime(Date.from(expiresAt));
            if (customClaims != null) {
                customClaims.forEach(builder::claim);
            }
            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .keyID(signingKey.getKeyID())
                    .type(JOSEObjectType.JWT)
                    .build();
            SignedJWT jwt = new SignedJWT(header, builder.build());
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed to sign UACRF envelope", e);
        }
    }

    public JWTClaimsSet verify(String token, RSAKey publicKey, String expectedAudience) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!jwt.verify(new RSASSAVerifier(publicKey.toRSAPublicKey()))) {
                throw new SecurityException("Invalid envelope signature");
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            if (claims.getAudience() == null || !claims.getAudience().contains(expectedAudience)) {
                throw new SecurityException("Audience mismatch: expected " + expectedAudience);
            }
            Instant now = clock.instant();
            if (claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(now)) {
                throw new SecurityException("Envelope authorization expired");
            }
            return claims;
        } catch (ParseException | JOSEException e) {
            throw new SecurityException("Malformed or unverifiable envelope token", e);
        }
    }
}
