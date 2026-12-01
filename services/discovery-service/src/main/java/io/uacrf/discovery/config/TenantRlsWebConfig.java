package io.uacrf.discovery.config;

import io.uacrf.outbox.TenantContext;
import io.uacrf.outbox.TenantRlsDataSource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.sql.DataSource;
import java.io.IOException;
import java.util.UUID;

/**
 * Activates PostgreSQL Row-Level Security (`app.tenant_id`) on every pooled connection
 * using the gateway-validated `X-UACRF-Tenant-Id` header or `tenantId` request parameter.
 */
@Configuration
public class TenantRlsWebConfig {

    @Bean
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

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    public OncePerRequestFilter tenantRlsFilter() {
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
                        // Let controller/validation handle malformed UUIDs cleanly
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
