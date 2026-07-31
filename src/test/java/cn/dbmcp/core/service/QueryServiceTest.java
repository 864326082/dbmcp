package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.QueryColumn;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.store.ProfileRepository;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryServiceTest {
    @Test
    void executeBindsParametersAppliesMaskingAndRecordsAudit() throws Exception {
        RecordingAdapter adapter = new RecordingAdapter();
        RecordingRepository repository = new RecordingRepository();
        QueryService service = new QueryService(
                repository,
                new ConnectionService(new DatabaseAdapterFactory(Map.of(DbType.MYSQL, adapter)), repository)
        );

        QueryResult result = service.execute(
                sampleDraft(),
                service.analyze("SELECT phone FROM users WHERE id = ?"),
                List.of(7, "active"),
                new QueryLimits(1, 5, 1024),
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of(7, "active"), adapter.parameters);
        assertEquals(new QueryLimits(1, 5, 1024), adapter.limits);
        assertEquals("138****6124", result.rows().getFirst().get("phone"));
        assertTrue(result.columns().getFirst().masked());
        assertEquals(1, repository.auditCount);
    }

    @Test
    void executionFailureDoesNotExposeRawSql() {
        RecordingAdapter adapter = new RecordingAdapter();
        adapter.failure = new SQLException("syntax error near SELECT secret FROM users", "42000", 1064);
        RecordingRepository repository = new RecordingRepository();
        QueryService service = new QueryService(
                repository,
                new ConnectionService(new DatabaseAdapterFactory(Map.of(DbType.MYSQL, adapter)), repository)
        );

        IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.execute(
                sampleDraft(),
                service.analyze("SELECT secret FROM users"),
                List.of(),
                QueryLimits.defaults(),
                SensitiveColumnSettings.defaults(),
                false
        ));

        assertTrue(error.getMessage().contains("SQLState=42000"));
        assertTrue(!error.getMessage().contains("secret"));
        assertEquals(1, repository.auditCount);
        assertTrue(!repository.lastAuditError.contains("SELECT"));
    }

    private ConnectionDraft sampleDraft() {
        return new ConnectionDraft(1L, "query-test", DbType.MYSQL, "127.0.0.1", 3306,
                "crm", "dbo", "root", "secret", null, true);
    }

    private static final class RecordingAdapter implements DatabaseAdapter {
        private List<Object> parameters = List.of();
        private QueryLimits limits;
        private Exception failure;

        @Override
        public DbType type() {
            return DbType.MYSQL;
        }

        @Override
        public String testConnection(ConnectionDraft draft) {
            return "ok";
        }

        @Override
        public List<cn.dbmcp.core.model.SchemaMetadata> loadSchemas(ConnectionDraft draft) {
            return List.of();
        }

        @Override
        public List<cn.dbmcp.core.model.TableMetadata> loadTables(ConnectionDraft draft, String schemaName) {
            return List.of();
        }

        @Override
        public List<cn.dbmcp.core.model.ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) {
            return List.of();
        }

        @Override
        public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) {
            return List.of();
        }

        @Override
        public boolean supportsReadQuery() {
            return true;
        }

        @Override
        public QueryResult executeReadQuery(ConnectionDraft draft,
                                            String sql,
                                            List<Object> parameters,
                                            QueryLimits limits) throws Exception {
            this.parameters = List.copyOf(parameters);
            this.limits = limits;
            if (failure != null) {
                throw failure;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("phone", "13800006124");
            return new QueryResult(
                    List.of(new QueryColumn("phone", "VARCHAR", "crm", "dbo", "users", "phone", true, false, null)),
                    List.of(row),
                    false,
                    "",
                    2L,
                    16L
            );
        }
    }

    private static final class RecordingRepository implements ProfileRepository {
        private int auditCount;
        private String lastAuditError = "";

        @Override
        public List<cn.dbmcp.core.model.MaskRule> findRules(long profileId) {
            return List.of();
        }

        @Override
        public long saveMcpQueryAudit(cn.dbmcp.core.model.McpQueryAudit audit) {
            auditCount++;
            lastAuditError = audit.errorMessage() == null ? "" : audit.errorMessage();
            return auditCount;
        }

        @Override
        public void initialize() {
        }

        @Override
        public List<cn.dbmcp.core.model.ConnectionProfile> findProfiles() {
            return List.of();
        }

        @Override
        public java.util.Optional<cn.dbmcp.core.model.ConnectionProfile> findProfile(long id) {
            return java.util.Optional.empty();
        }

        @Override
        public ConnectionDraft loadDraft(long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long saveConnection(ConnectionDraft draft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteConnection(long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long saveRule(cn.dbmcp.core.model.MaskRule rule) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteRule(long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public cn.dbmcp.config.AppSettings loadAppSettings(String defaultMavenCommand) {
            return cn.dbmcp.config.AppSettings.defaults(defaultMavenCommand);
        }

        @Override
        public void saveAppSettings(cn.dbmcp.config.AppSettings settings) {
        }

        @Override
        public SensitiveColumnSettings loadSensitiveColumnSettings() {
            return SensitiveColumnSettings.defaults();
        }

        @Override
        public void saveSensitiveColumnSettings(SensitiveColumnSettings settings) {
        }

        @Override
        public boolean loadAutoSensitiveMaskEnabled(long profileId) {
            return false;
        }

        @Override
        public void saveAutoSensitiveMaskEnabled(long profileId, boolean enabled) {
        }

        @Override
        public boolean loadMcpWriteEnabled(long profileId) {
            return false;
        }

        @Override
        public void saveMcpWriteEnabled(long profileId, boolean enabled) {
        }

        @Override
        public long saveMcpWriteAudit(cn.dbmcp.core.model.McpWriteAudit audit) {
            throw new UnsupportedOperationException();
        }
    }
}
