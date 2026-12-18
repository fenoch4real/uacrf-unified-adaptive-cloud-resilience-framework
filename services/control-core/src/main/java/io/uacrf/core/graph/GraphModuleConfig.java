package io.uacrf.core.graph;

import io.uacrf.core.graph.service.Neo4jGraphGateway;
import io.uacrf.outbox.SandboxEnvironmentResetHook;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GraphModuleConfig {

    @Bean
    SandboxEnvironmentResetHook neo4jSandboxResetHook(Neo4jGraphGateway neo4jGateway) {
        return neo4jGateway::flushEnvironmentSubgraph;
    }
}
