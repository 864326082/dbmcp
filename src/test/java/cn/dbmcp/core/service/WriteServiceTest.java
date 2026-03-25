package cn.dbmcp.core.service;

import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.SqlChangeAnalysis;
import cn.dbmcp.core.model.TableMetadata;
import cn.dbmcp.core.model.WriteExecutionResult;
import cn.dbmcp.core.store.ProfileRepository;
import cn.dbmcp.core.store.SQLiteProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WriteServiceTest {
    @TempDir
    Path tempDir;

    private Path databaseFile;
    private SQLiteProfileRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        databaseFile = tempDir.resolve("profiles.sqlite");
        repository = new SQLiteProfileRepository(databaseFile, new CryptoService(tempDir.resolve("master.key")));
        repository.initialize();
    }

    @Test
    void executeWritesAuditAndReturnsUpdateCount() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "writer-success", "secret"));
        FakeWritableAdapter adapter = new FakeWritableAdapter(3, null);
        WriteService service = new WriteService(repository, connectionServiceWithAdapter(adapter));

        SqlChangeAnalysis analysis = service.analyze("UPDATE users SET name = 'Alice' WHERE id = 1;");
        WriteExecutionResult result = service.execute(repository.loadDraft(profileId), analysis, false);

        assertTrue(result.committed());
        assertEquals(3, result.updateCount());
        assertTrue(result.auditId() > 0);
        assertEquals(List.of("UPDATE users SET name = 'Alice' WHERE id = 1"), adapter.executedSql());
        assertEquals(1, auditCount(true));
    }

    @Test
    void executeFailureStillWritesAudit() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "writer-failure", "secret"));
        FakeWritableAdapter adapter = new FakeWritableAdapter(0, new IllegalStateException("boom"));
        WriteService service = new WriteService(repository, connectionServiceWithAdapter(adapter));

        SqlChangeAnalysis analysis = service.analyze("DELETE FROM users WHERE id = 1");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.execute(repository.loadDraft(profileId), analysis, false));

        assertTrue(error.getMessage().contains("IllegalStateException"));
        assertFalse(error.getMessage().contains("boom"));
        assertEquals(1, auditCount(false));
        assertTrue(latestAuditErrorMessage().contains("IllegalStateException"));
        assertFalse(latestAuditErrorMessage().contains("boom"));
    }

    @Test
    void executeFailureSanitizesSqlExceptionDetails() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "writer-sql-failure", "secret"));
        FakeWritableAdapter adapter = new FakeWritableAdapter(
                0,
                new SQLException("syntax error near UPDATE users SET password='secret' WHERE id = 1", "42000", 1064)
        );
        WriteService service = new WriteService(repository, connectionServiceWithAdapter(adapter));

        SqlChangeAnalysis analysis = service.analyze("UPDATE users SET password = 'secret' WHERE id = 1");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.execute(repository.loadDraft(profileId), analysis, false));

        assertTrue(error.getMessage().contains("SQLState=42000"));
        assertTrue(error.getMessage().contains("Code=1064"));
        assertFalse(error.getMessage().contains("password"));
        assertEquals(1, auditCount(false));
        assertTrue(latestAuditErrorMessage().contains("SQLState=42000"));
        assertFalse(latestAuditErrorMessage().contains("password"));
    }

    @Test
    void executeStillReturnsCommittedWhenAuditPersistenceFailsAfterCommit() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "writer-audit-failure", "secret"));
        FakeWritableAdapter adapter = new FakeWritableAdapter(2, null);
        WriteService service = new WriteService(
                auditFailingRepository(new SQLException("disk full")),
                connectionServiceWithAdapter(adapter)
        );

        SqlChangeAnalysis analysis = service.analyze("UPDATE users SET name = 'Alice' WHERE id = 1");
        WriteExecutionResult result = service.execute(repository.loadDraft(profileId), analysis, false);

        assertTrue(result.committed());
        assertEquals(2, result.updateCount());
        assertEquals(WriteService.MISSING_AUDIT_ID, result.auditId());
        assertTrue(result.message().contains("请勿"));
        assertEquals(List.of("UPDATE users SET name = 'Alice' WHERE id = 1"), adapter.executedSql());
        assertEquals(0, auditCount(true));
    }

    @Test
    void executeDdlRequiresConfirmation() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "writer-ddl", "secret"));
        FakeWritableAdapter adapter = new FakeWritableAdapter(0, null);
        WriteService service = new WriteService(repository, connectionServiceWithAdapter(adapter));

        SqlChangeAnalysis analysis = service.analyze("ALTER TABLE users ADD COLUMN nickname VARCHAR(32)");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.execute(repository.loadDraft(profileId), analysis, false));

        assertTrue(error.getMessage().contains("confirmed=true"));
        assertTrue(adapter.executedSql().isEmpty());
    }

    private ProfileRepository auditFailingRepository(Exception failure) {
        return (ProfileRepository) Proxy.newProxyInstance(
                ProfileRepository.class.getClassLoader(),
                new Class<?>[]{ProfileRepository.class},
                (proxy, method, args) -> {
                    if ("saveMcpWriteAudit".equals(method.getName())) {
                        throw failure;
                    }
                    try {
                        return method.invoke(repository, args);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                }
        );
    }

    private ConnectionService connectionServiceWithAdapter(DatabaseAdapter adapter) throws Exception {
        DatabaseAdapterFactory adapterFactory = new DatabaseAdapterFactory();
        Field adaptersField = DatabaseAdapterFactory.class.getDeclaredField("adapters");
        adaptersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<DbType, DatabaseAdapter> adapters = (Map<DbType, DatabaseAdapter>) adaptersField.get(adapterFactory);
        adapters.put(adapter.type(), adapter);
        return new ConnectionService(adapterFactory, repository);
    }

    private int auditCount(boolean success) throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT COUNT(*)
                     FROM mcp_write_audit
                     WHERE success = ?
                     """)) {
            statement.setInt(1, success ? 1 : 0);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }

    private String latestAuditErrorMessage() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT error_message
                     FROM mcp_write_audit
                     ORDER BY id DESC
                     LIMIT 1
                     """);
             ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next() ? resultSet.getString(1) : null;
        }
    }

    private ConnectionDraft sampleDraft(Long id, String name, String password) {
        return new ConnectionDraft(
                id,
                name,
                DbType.MYSQL,
                "127.0.0.1",
                3306,
                "crm",
                "dbo",
                "root",
                password,
                null,
                true
        );
    }

    private static final class FakeWritableAdapter implements DatabaseAdapter {
        private final int updateCount;
        private final Exception failure;
        private final List<String> executedSql = new ArrayList<>();

        private FakeWritableAdapter(int updateCount, Exception failure) {
            this.updateCount = updateCount;
            this.failure = failure;
        }

        @Override
        public DbType type() {
            return DbType.MYSQL;
        }

        @Override
        public String testConnection(ConnectionDraft draft) {
            return "ok";
        }

        @Override
        public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) {
            return List.of();
        }

        @Override
        public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) {
            return List.of();
        }

        @Override
        public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) {
            return List.of();
        }

        @Override
        public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) {
            return List.of();
        }

        @Override
        public boolean supportsWriteSql() {
            return true;
        }

        @Override
        public int executeWriteSql(ConnectionDraft draft, String sql) throws Exception {
            executedSql.add(sql);
            if (failure != null) {
                throw failure;
            }
            return updateCount;
        }

        private List<String> executedSql() {
            return executedSql;
        }
    }
}
