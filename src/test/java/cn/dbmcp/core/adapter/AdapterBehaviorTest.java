package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AdapterBehaviorTest {
    @Test
    void sqlServerDefaultsToNonEncryptedConnectionButAllowsOverrides() {
        SqlServerAdapter adapter = new SqlServerAdapter();

        Properties defaults = adapter.buildProperties(new ConnectionDraft(
                null,
                "sqlserver",
                DbType.SQL_SERVER,
                "localhost",
                1433,
                "master",
                "dbo",
                "user",
                "secret",
                null,
                true
        ));

        assertEquals("false", defaults.getProperty("encrypt"));
        assertEquals("true", defaults.getProperty("trustServerCertificate"));
        assertEquals("10", defaults.getProperty("loginTimeout"));

        Properties overrides = adapter.buildProperties(new ConnectionDraft(
                null,
                "sqlserver",
                DbType.SQL_SERVER,
                "localhost",
                1433,
                "master",
                "dbo",
                "user",
                "secret",
                "encrypt=true;trustServerCertificate=false;loginTimeout=5",
                true
        ));

        assertEquals("true", overrides.getProperty("encrypt"));
        assertEquals("false", overrides.getProperty("trustServerCertificate"));
        assertEquals("5", overrides.getProperty("loginTimeout"));
    }

    @Test
    void damengIgnoresDatabaseNameWhenBuildingJdbcUrl() {
        DamengAdapter adapter = new DamengAdapter();
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "dameng",
                DbType.DAMENG,
                "192.168.141.128",
                5236,
                "DAMENG",
                "SYSDBA",
                "SYSDBA",
                "secret",
                null,
                true
        );

        assertEquals("jdbc:dm://192.168.141.128:5236", adapter.buildJdbcUrl(draft));
    }

    @Test
    void sqlServerBuildsBabelfishNamespaceFromCatalogAndSchema() {
        assertEquals("master_dbo", SqlServerAdapter.toBabelfishNamespace("master", "dbo"));
        assertEquals("appdb_reporting", SqlServerAdapter.toBabelfishNamespace("appdb", "reporting"));
        assertNull(SqlServerAdapter.toBabelfishNamespace(null, "dbo"));
        assertNull(SqlServerAdapter.toBabelfishNamespace("master", null));
    }

    @Test
    void postgresqlBuildsStandardJdbcUrl() {
        PostgresqlAdapter adapter = new PostgresqlAdapter();
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "postgresql",
                DbType.POSTGRESQL,
                "192.168.141.128",
                5432,
                "appdb",
                "public",
                "dbmcp",
                "secret",
                null,
                true
        );

        assertEquals("jdbc:postgresql://192.168.141.128:5432/appdb", adapter.buildJdbcUrl(draft));
    }

    @Test
    void kingbaseBuildsStandardJdbcUrl() {
        KingbaseEsAdapter adapter = new KingbaseEsAdapter();
        ConnectionDraft draft = new ConnectionDraft(
                null,
                "kingbase",
                DbType.KINGBASE_ES,
                "192.168.141.128",
                54321,
                "test",
                "public",
                "system",
                "secret",
                null,
                true
        );

        assertEquals("jdbc:kingbase8://192.168.141.128:54321/test", adapter.buildJdbcUrl(draft));
    }

    @Test
    void postgresqlPreviewSqlUsesLimitAndPrimaryKeyOrdering() throws Exception {
        TestPreviewAdapter adapter = new TestPreviewAdapter(DbType.POSTGRESQL);
        String sql = adapter.previewSql(previewConnection("\"", "appdb", "id"), "public", "users", 20);

        assertEquals("SELECT * FROM \"public\".\"users\" ORDER BY \"id\" LIMIT 20", sql);
    }

    @Test
    void sqlServerPreviewSqlUsesTopAndPrimaryKeyOrdering() throws Exception {
        TestPreviewAdapter adapter = new TestPreviewAdapter(DbType.SQL_SERVER);
        String sql = adapter.previewSql(previewConnection("\"", "master", "id"), "dbo", "users", 10);

        assertEquals("SELECT TOP 10 * FROM \"dbo\".\"users\" ORDER BY \"id\"", sql);
    }

    @Test
    void oraclePreviewSqlUsesRownumWrapperAndOmitsOrderByWithoutPrimaryKey() throws Exception {
        TestPreviewAdapter adapter = new TestPreviewAdapter(DbType.ORACLE);
        String sql = adapter.previewSql(previewConnection("\"", null), "DBMCP", "ARTICLES", 15);

        assertEquals("SELECT * FROM (SELECT * FROM \"DBMCP\".\"ARTICLES\") WHERE ROWNUM <= 15", sql);
    }

    private Connection previewConnection(String quote, String catalog, String... primaryKeyColumns) {
        DatabaseMetaData metaData = (DatabaseMetaData) Proxy.newProxyInstance(
                DatabaseMetaData.class.getClassLoader(),
                new Class[]{DatabaseMetaData.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getIdentifierQuoteString" -> quote;
                    case "getPrimaryKeys" -> primaryKeysResultSet(primaryKeyColumns);
                    default -> defaultValue(method.getReturnType());
                }
        );

        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMetaData" -> metaData;
                    case "getCatalog" -> catalog;
                    default -> defaultValue(method.getReturnType());
                }
        );
    }

    private ResultSet primaryKeysResultSet(String... primaryKeyColumns) {
        final int[] index = {-1};
        return (ResultSet) Proxy.newProxyInstance(
                ResultSet.class.getClassLoader(),
                new Class[]{ResultSet.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "next" -> ++index[0] < primaryKeyColumns.length;
                    case "getString" -> primaryKeyColumns[index[0]];
                    case "getShort" -> (short) (index[0] + 1);
                    default -> defaultValue(method.getReturnType());
                }
        );
    }

    private Object defaultValue(Class<?> returnType) {
        if (!returnType.isPrimitive()) {
            return null;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == float.class) {
            return 0F;
        }
        if (returnType == double.class) {
            return 0D;
        }
        if (returnType == char.class) {
            return '\0';
        }
        return null;
    }

    private static final class TestPreviewAdapter extends AbstractJdbcAdapter {
        private final DbType type;

        private TestPreviewAdapter(DbType type) {
            this.type = type;
        }

        @Override
        public DbType type() {
            return type;
        }

        @Override
        protected String driverClassName() {
            return "test-driver";
        }

        @Override
        protected String buildJdbcUrl(ConnectionDraft draft) {
            return "jdbc:test";
        }

        private String previewSql(Connection connection, String schemaName, String tableName, int limit) throws Exception {
            return buildPreviewSql(connection, schemaName, tableName, limit);
        }
    }
}
