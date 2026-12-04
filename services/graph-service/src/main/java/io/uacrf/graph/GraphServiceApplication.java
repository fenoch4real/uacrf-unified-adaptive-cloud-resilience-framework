package io.uacrf.graph;

import io.uacrf.graph.service.Neo4jGraphGateway;
import io.uacrf.outbox.SandboxEnvironmentResetHook;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class GraphServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(GraphServiceApplication.class, args);
    }

    @Bean
    SandboxEnvironmentResetHook neo4jSandboxResetHook(Neo4jGraphGateway neo4jGateway) {
        return neo4jGateway::flushEnvironmentSubgraph;
    }
}
