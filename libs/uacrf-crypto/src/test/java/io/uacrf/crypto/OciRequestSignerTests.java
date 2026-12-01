package io.uacrf.crypto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OciRequestSignerTests {

    @Test
    void signsGetAndPostRequestsWithPkcs8PemAndResolvesIniConfig(@TempDir Path tempDir) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        String pemHeader = "-----BEGIN " + "PRIVATE KEY-----";
        String pemFooter = "-----END " + "PRIVATE KEY-----";
        String pem = pemHeader + "\n"
                + Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded())
                + "\n" + pemFooter + "\nOCI_API_KEY\n";

        Path keyFile = tempDir.resolve("oci_api_key.pem");
        Files.writeString(keyFile, pem);
        Path configFile = tempDir.resolve("config");
        Files.writeString(configFile, """
                [DEFAULT]
                user=ocid1.user.oc1..u123
                fingerprint=aa:bb:cc:dd:ee
                tenancy=ocid1.tenancy.oc1..t123
                region=us-ashburn-1
                key_file=%s
                """.formatted(keyFile.toString()));

        var resolved = OciRequestSignerSupport.resolveCredentials(
                "", "", "", "", "", configFile.toString(), "DEFAULT", "", "", Map.of(), tempDir.toString());
        assertTrue(resolved.isComplete());
        assertEquals("ocid1.tenancy.oc1..t123", resolved.tenancyOcid());
        assertEquals("us-ashburn-1", resolved.region());

        Instant ts = Instant.parse("2026-12-01T05:45:00Z");
        Map<String, String> postHeaders = OciRequestSignerSupport.signRequest(
                "POST",
                URI.create("https://query.us-ashburn-1.oci.oraclecloud.com/20180409/resources"),
                "application/json",
                "{\"type\":\"Structured\"}".getBytes(StandardCharsets.UTF_8),
                resolved,
                ts
        );
        assertTrue(postHeaders.get("Authorization").startsWith(
                "Signature version=\"1\",headers=\"(request-target) date host x-content-sha256 content-type content-length\",keyId=\"ocid1.tenancy.oc1..t123/ocid1.user.oc1..u123/aa:bb:cc:dd:ee\",algorithm=\"rsa-sha256\",signature=\""));
        assertNotNull(postHeaders.get("x-content-sha256"));
        assertEquals("Tue, 01 Dec 2026 05:45:00 GMT", postHeaders.get("date"));

        Map<String, String> getHeaders = OciRequestSignerSupport.signRequest(
                "GET",
                URI.create("https://audit.us-ashburn-1.oci.oraclecloud.com/20190901/auditEvents?compartmentId=ocid1.tenancy.oc1..t123"),
                null,
                null,
                resolved,
                ts
        );
        assertTrue(getHeaders.get("Authorization").contains("headers=\"(request-target) date host\""));
        assertNull(getHeaders.get("x-content-sha256"));
    }
}
