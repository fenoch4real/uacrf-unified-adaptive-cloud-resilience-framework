package io.uacrf.outbox;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.sql.DataSource;
import java.io.IOException;
import java.util.UUID;

/**
 * Shared Spring Boot AutoConfiguration activating PostgreSQL Row-Level Security (`app.tenant_id`)
 * across all 12 database-backed UACRF services via {@link TenantRlsDataSource} and HTTP tenant filter propagation.
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration"
})
@ConditionalOnClass({DataSource.class, TenantRlsDataSource.class})
public class TenantRlsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "rlsDataSourcePostProcessor")
    static BeanPostProcessor rlsDataSourcePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof DataSource ds && !(bean instanceof TenantRlsDataSource)) {
                    return new TenantRlsDataSource(ds);
                }
                return bean;
            }
        };
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(OncePerRequestFilter.class)
    static class ServletTenantRlsFilterConfig {

        @Bean
        @ConditionalOnMissingBean(name = "tenantRlsFilter")
        @Order(Ordered.HIGHEST_PRECEDENCE + 10)
        OncePerRequestFilter tenantRlsFilter() {
            return new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(
                        HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                        throws ServletException, IOException {
                    String rawTenant = request.getHeader("X-UACRF-Tenant-Id");
                    if (rawTenant == null || rawTenant.isBlank()) {
                        rawTenant = request.getParameter("tenantId");
                    }
                    if (rawTenant != null && !rawTenant.isBlank()) {
                        try {
                            TenantContext.setTenantId(UUID.fromString(rawTenant.trim()));
                        } catch (IllegalArgumentException ignored) {
                            // Validation layer handles invalid UUID inputs cleanly
                        }
                    }
                    try {
                        filterChain.doFilter(request, response);
                    } finally {
                        TenantContext.clear();
                    }
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass({RestController.class, JdbcTemplate.class})
    @ConditionalOnProperty(name = "uacrf.sandbox.flush-enabled", havingValue = "true")
    static class SandboxFlushEndpointConfig {

        @Bean
        @ConditionalOnMissingBean
        SandboxFlushController sandboxFlushController(
                ObjectProvider<DataSource> dataSourceProvider,
                ObjectProvider<SandboxEnvironmentResetHook> hooks) {
            return new SandboxFlushController(dataSourceProvider.getIfAvailable(), hooks.orderedStream().toList());
        }
    }
}
