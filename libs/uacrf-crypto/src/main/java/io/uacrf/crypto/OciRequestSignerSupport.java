package io.uacrf.crypto;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Dependency-free Oracle Cloud Infrastructure (OCI) Request Signature Version 1 signer (rsa-sha256)
 * and ~/.oci/config INI + PEM key resolver supporting both PKCS#8 and PKCS#1 RSA private keys.
 */
public final class OciRequestSignerSupport {

    private static final DateTimeFormatter RFC_1123_GMT =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).withZone(ZoneOffset.UTC);

    // PKCS#8 AlgorithmIdentifier for rsaEncryption (OID 1.2.840.113549.1.1.1) + NULL
    private static final byte[] RSA_PKCS8_ALGO_ID = new byte[]{
            0x30, 0x0d,
            0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01,
            0x05, 0x00
    };

    private OciRequestSignerSupport() {
    }

    public record OciCredentials(
            String tenancyOcid,
            String userOcid,
            String fingerprint,
            String privateKeyPem,
            String region,
            String compartmentOcid) {
        public boolean isComplete() {
            return notBlank(tenancyOcid) && notBlank(userOcid)
                    && notBlank(fingerprint) && notBlank(privateKeyPem);
        }

        public String effectiveCompartmentOcid() {
            return notBlank(compartmentOcid) ? compartmentOcid.trim() : (tenancyOcid == null ? "" : tenancyOcid.trim());
        }
    }

    /**
     * Resolves OCI credentials in order:
     * explicit values -> OCI_* environment variables -> ~/.oci/config INI profile.
     */
    public static OciCredentials resolveCredentials(
            String explicitTenancyOcid,
            String explicitUserOcid,
            String explicitFingerprint,
            String explicitKeyFile,
            String explicitPrivateKeyPem,
            String explicitConfigFile,
            String profileName,
            String explicitRegion,
            String explicitCompartmentOcid,
            Map<String, String> env,
            String userHome) {
        String tenancy = firstNonBlank(explicitTenancyOcid, envVal(env, "OCI_TENANCY_OCID"), envVal(env, "OCI_TENANCY"));
        String user = firstNonBlank(explicitUserOcid, envVal(env, "OCI_USER_OCID"), envVal(env, "OCI_USER"));
        String fingerprint = firstNonBlank(explicitFingerprint, envVal(env, "OCI_FINGERPRINT"));
        String keyFile = firstNonBlank(explicitKeyFile, envVal(env, "OCI_KEY_FILE"));
        String keyPem = firstNonBlank(explicitPrivateKeyPem, envVal(env, "OCI_PRIVATE_KEY"));
        String region = firstNonBlank(explicitRegion, envVal(env, "OCI_REGION"), "us-ashburn-1");
        String compartment = firstNonBlank(explicitCompartmentOcid, envVal(env, "OCI_COMPARTMENT_OCID"));

        if (!notBlank(keyPem) && notBlank(keyFile)) {
            keyPem = readPemIfExists(expandHome(keyFile, userHome));
        }
        if (notBlank(tenancy) && notBlank(user) && notBlank(fingerprint) && notBlank(keyPem)) {
            return new OciCredentials(tenancy.trim(), user.trim(), fingerprint.trim(), keyPem, region.trim(), compartment.trim());
        }

        Path configPath = resolveConfigFilePath(explicitConfigFile, env, userHome);
        if (configPath != null && Files.isRegularFile(configPath)) {
            String targetProfile = notBlank(profileName)
                    ? profileName.trim()
                    : firstNonBlank(envVal(env, "OCI_CLI_PROFILE"), "DEFAULT");
            Map<String, String> profileVals = readIniProfile(configPath, targetProfile);
            tenancy = firstNonBlank(tenancy, profileVals.get("tenancy"));
            user = firstNonBlank(user, profileVals.get("user"));
            fingerprint = firstNonBlank(fingerprint, profileVals.get("fingerprint"));
            region = firstNonBlank(explicitRegion, envVal(env, "OCI_REGION"), profileVals.get("region"), "us-ashburn-1");
            compartment = firstNonBlank(compartment, profileVals.get("compartment"), tenancy);
            if (!notBlank(keyPem)) {
                String cfgKeyFile = firstNonBlank(keyFile, profileVals.get("key_file"));
                if (notBlank(cfgKeyFile)) {
                    keyPem = readPemIfExists(expandHome(cfgKeyFile, userHome));
                }
            }
        }

        return new OciCredentials(
                nullToEmpty(tenancy).trim(),
                nullToEmpty(user).trim(),
                nullToEmpty(fingerprint).trim(),
                nullToEmpty(keyPem),
                nullToEmpty(region).trim(),
                nullToEmpty(compartment).trim()
        );
    }

    static Path resolveConfigFilePath(String explicitConfigFile, Map<String, String> env, String userHome) {
        if (notBlank(explicitConfigFile)) {
            return Path.of(expandHome(explicitConfigFile.trim(), userHome));
        }
        String envCfg = envVal(env, "OCI_CLI_CONFIG_FILE");
        if (notBlank(envCfg)) {
            return Path.of(expandHome(envCfg.trim(), userHome));
        }
        if (notBlank(userHome)) {
            return Path.of(userHome.trim(), ".oci", "config");
        }
        return null;
    }

    static Map<String, String> readIniProfile(Path file, String profileName) {
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            String activeSection = "";
            Map<String, String> out = new LinkedHashMap<>();
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                    continue;
                }
                if (line.startsWith("[") && line.endsWith("]")) {
                    activeSection = line.substring(1, line.length() - 1).trim();
                    continue;
                }
                if (!profileName.equals(activeSection)) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                out.put(line.substring(0, eq).trim().toLowerCase(Locale.ROOT), line.substring(eq + 1).trim());
            }
            return out;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read OCI config file [" + file.getFileName() + "]: " + ex.getMessage(), ex);
        }
    }

    /**
     * Signs an HTTP request using OCI Request Signature Version 1 (rsa-sha256) and returns
     * HTTP headers ready to attach to RestClient (date, Authorization, and x-content-sha256 for body requests).
     */
    public static Map<String, String> signRequest(
            String httpMethod,
            URI uri,
            String contentType,
            byte[] payloadBytes,
            OciCredentials creds,
            Instant timestamp) {
        if (creds == null || !creds.isComplete()) {
            throw new IllegalArgumentException("Incomplete OCI credentials: tenancy, user, fingerprint, and private key are required.");
        }
        String method = httpMethod == null ? "GET" : httpMethod.trim().toLowerCase(Locale.ROOT);
        byte[] body = payloadBytes == null ? new byte[0] : payloadBytes;
        String dateHeader = RFC_1123_GMT.format(timestamp == null ? Instant.now() : timestamp);

        String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
        String target = (uri.getRawQuery() == null || uri.getRawQuery().isEmpty())
                ? method + " " + path
                : method + " " + path + "?" + uri.getRawQuery();
        String host = uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();

        boolean hasBody = "post".equals(method) || "put".equals(method) || "patch".equals(method);
        String resolvedContentType = notBlank(contentType) ? contentType.trim() : "application/json";

        StringBuilder signingString = new StringBuilder()
                .append("(request-target): ").append(target).append('\n')
                .append("date: ").append(dateHeader).append('\n')
                .append("host: ").append(host);

        String signedHeaders;
        String contentSha256 = null;
        if (hasBody) {
            contentSha256 = sha256Base64(body);
            signingString.append('\n')
                    .append("x-content-sha256: ").append(contentSha256).append('\n')
                    .append("content-type: ").append(resolvedContentType).append('\n')
                    .append("content-length: ").append(body.length);
            signedHeaders = "(request-target) date host x-content-sha256 content-type content-length";
        } else {
            signedHeaders = "(request-target) date host";
        }

        String signatureB64 = signSha256Rsa(signingString.toString(), creds.privateKeyPem());
        String keyId = creds.tenancyOcid().trim() + "/" + creds.userOcid().trim() + "/" + creds.fingerprint().trim();
        String authHeader = "Signature version=\"1\",headers=\"" + signedHeaders
                + "\",keyId=\"" + keyId
                + "\",algorithm=\"rsa-sha256\",signature=\"" + signatureB64 + "\"";

        Map<String, String> out = new LinkedHashMap<>();
        out.put("Authorization", authHeader);
        out.put("date", dateHeader);
        if (contentSha256 != null) {
            out.put("x-content-sha256", contentSha256);
        }
        return out;
    }

    static PrivateKey parsePrivateKey(String pem) {
        if (!notBlank(pem)) {
            throw new IllegalArgumentException("OCI RSA private key PEM is blank.");
        }
        if (pem.contains("ENCRYPTED") || pem.contains("Proc-Type: 4,ENCRYPTED")) {
            throw new IllegalArgumentException("Encrypted OCI private keys with passphrase are not supported directly; export an unencrypted PEM key for UACRF.");
        }
        try {
            String pkcs1Type = "RSA PRIVATE " + "KEY";
            String pkcs8Type = "PRIVATE " + "KEY";
            boolean isPkcs1 = pem.contains(pkcs1Type);
            String keyType = isPkcs1 ? pkcs1Type : pkcs8Type;
            String beginMarker = "-----BEGIN " + keyType + "-----";
            String endMarker = "-----END " + keyType + "-----";
            int beginIdx = pem.indexOf(beginMarker);
            int endIdx = pem.indexOf(endMarker);
            // Ignore any trailing OCI Console footer metadata (such as OCI_API_KEY after END PRIVATE KEY).
            String block = (beginIdx >= 0 && endIdx > beginIdx)
                    ? pem.substring(beginIdx + beginMarker.length(), endIdx)
                    : pem.replace(beginMarker, "").replace(endMarker, "");
            String clean = block.replaceAll("\\s+", "");
            byte[] decoded = Base64.getDecoder().decode(clean);
            byte[] pkcs8Bytes = isPkcs1 ? wrapPkcs1InPkcs8(decoded) : decoded;
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8Bytes));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse OCI RSA private key PEM: " + ex.getMessage(), ex);
        }
    }

    private static byte[] wrapPkcs1InPkcs8(byte[] pkcs1Bytes) {
        // PrivateKeyInfo ::= SEQUENCE { version INTEGER(0), privateKeyAlgorithm, privateKey OCTET STRING }
        byte[] version = new byte[]{0x02, 0x01, 0x00};
        byte[] octetString = encodeDerTag(0x04, pkcs1Bytes);
        ByteArrayOutputStream inner = new ByteArrayOutputStream();
        inner.writeBytes(version);
        inner.writeBytes(RSA_PKCS8_ALGO_ID);
        inner.writeBytes(octetString);
        return encodeDerTag(0x30, inner.toByteArray());
    }

    private static byte[] encodeDerTag(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = content.length;
        if (len < 128) {
            out.write(len);
        } else if (len < 256) {
            out.write(0x81);
            out.write(len);
        } else {
            out.write(0x82);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
        }
        out.writeBytes(content);
        return out.toByteArray();
    }

    private static String signSha256Rsa(String signingString, String privateKeyPem) {
        try {
            PrivateKey key = parsePrivateKey(privateKeyPem);
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(key);
            sig.update(signingString.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sig.sign());
        } catch (IllegalStateException | IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute OCI RSA-SHA256 signature", ex);
        }
    }

    private static String sha256Base64(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String readPemIfExists(String pathStr) {
        if (!notBlank(pathStr)) {
            return "";
        }
        try {
            Path p = Path.of(pathStr.trim());
            return Files.isRegularFile(p) ? Files.readString(p, StandardCharsets.UTF_8) : "";
        } catch (Exception ex) {
            return "";
        }
    }

    private static String expandHome(String pathStr, String userHome) {
        if (pathStr != null && pathStr.startsWith("~/") && notBlank(userHome)) {
            return Path.of(userHome.trim(), pathStr.substring(2)).toString();
        }
        return pathStr;
    }

    private static String envVal(Map<String, String> env, String key) {
        return env == null ? null : env.get(key);
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return "";
        }
        for (String c : candidates) {
            if (notBlank(c)) {
                return c;
            }
        }
        return "";
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
