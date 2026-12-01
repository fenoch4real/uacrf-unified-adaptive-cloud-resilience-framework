package io.uacrf.outbox;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * JDBC DataSource wrapper that enforces PostgreSQL Row-Level Security (`app.tenant_id`)
 * for every checked-out connection when {@link TenantContext#getTenantId()} is bound,
 * and clears `app.tenant_id` cleanly before returning pooled connections.
 */
public class TenantRlsDataSource extends DelegatingDataSource {

    public TenantRlsDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return wrapWithRls(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return wrapWithRls(super.getConnection(username, password));
    }

    private Connection wrapWithRls(Connection delegate) throws SQLException {
        UUID tenantId = TenantContext.getTenantId();
        applySessionTenant(delegate, tenantId != null ? tenantId.toString() : "");
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName()) && (args == null || args.length == 0)) {
                        try {
                            applySessionTenant(delegate, "");
                        } catch (SQLException ignored) {
                            // Connection may already be broken or closed; ensure delegate closes cleanly
                        }
                    }
                    if ("equals".equals(method.getName()) && args != null && args.length == 1) {
                        return proxy == args[0] || delegate.equals(args[0]);
                    }
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getTargetException();
                    }
                }
        );
    }

    private static void applySessionTenant(Connection conn, String value) throws SQLException {
        if (conn.isClosed()) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, false)")) {
            ps.setString(1, value);
            ps.execute();
        }
    }
}
