package io.uacrf.core.graph;

import io.uacrf.core.graph.api.GraphDtos.ProjectEdgeInput;
import io.uacrf.core.graph.api.GraphDtos.ProjectEdgesRequest;
import io.uacrf.core.graph.service.KnowledgeGraphService;
import io.uacrf.core.graph.service.Neo4jGraphGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class, 
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "uacrf.sandbox.flush-enabled=true"
)
@Testcontainers
class SandboxFlushIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static Neo4jContainer<?> neo4j = new Neo4jContainer<>("neo4j:5.26-community")
            .withoutAuthentication();

    @DynamicPropertySource
    static void registerNeo4jProps(DynamicPropertyRegistry registry) {
        registry.add("uacrf.graph.neo4j.enabled", () -> "true");
        registry.add("uacrf.graph.neo4j.uri", neo4j::getBoltUrl);
        registry.add("uacrf.graph.neo4j.username", () -> "neo4j");
        registry.add("uacrf.graph.neo4j.password", () -> "");
    }

    @LocalServerPort
    private int port;

    @Autowired
    private KnowledgeGraphService graphService;

    @Autowired
    private Neo4jGraphGateway neo4jGateway;

    @Test
    void flushesEnvironmentScopedRowsAndNeo4jSubgraphWhenEnabled() throws Exception {
        UUID tenantId = UUID.fromString("11111111-1111-7111-8111-111111111111");
        UUID envId = UUID.randomUUID();

        graphService.projectEdges(new ProjectEdgesRequest(tenantId, envId, List.of(
                new ProjectEdgeInput("urn:uacrf:svc:alpha", "Service", "Alpha", "DEPENDS_ON",
                        "urn:uacrf:svc:beta", "Service", "Beta", "MANDATORY", "CONFIRMED", "Test trace", false)
        )));
        assertEquals(2, neo4jGateway.countProjectedNodesInNeo4j(tenantId, envId));

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/v1/internal/sandbox/flush?tenantId=" + tenantId + "&environmentId=" + envId))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> resp = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, resp.statusCode(), () -> "Expected 200 FLUSHED but got " + resp.statusCode() + ": " + resp.body());
        assertTrue(resp.body().contains("\"FLUSHED\""), resp.body());
        assertEquals(0, neo4jGateway.countProjectedNodesInNeo4j(tenantId, envId));
    }
}
