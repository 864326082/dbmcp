package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMaskOverview;
import cn.dbmcp.core.model.TableMetadata;
import cn.dbmcp.core.store.ProfileRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MetadataServiceTest {
    @Test
    void loadTableMaskOverviewExposesDetailedColumnStatesAndPreviewData() throws Exception {
        StubRepository repository = new StubRepository();
        repository.rules = List.of(new MaskRule(1L, 42L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.ALLOW, null, null, null));

        StubAdapter adapter = new StubAdapter();
        adapter.columns = List.of(
                new ColumnMetadata("dbo", "users", "phone", "VARCHAR", 20, true, null),
                new ColumnMetadata("dbo", "users", "email", "VARCHAR", 100, true, null),
                new ColumnMetadata("dbo", "users", "note", "VARCHAR", 200, true, null)
        );
        adapter.rows = List.of(sampleRow());

        MetadataService service = new MetadataService(repository, connectionService(adapter, repository));
        ConnectionDraft draft = sampleDraft();

        TableMaskOverview overview = service.loadTableMaskOverview(
                draft,
                "dbo",
                "users",
                3,
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                true
        );

        assertEquals(List.of("phone", "email", "note"), overview.previewData().columns());
        assertEquals("13800006124", overview.previewData().rows().getFirst().get("phone"));
        assertEquals("85****7@e******.com", overview.previewData().rows().getFirst().get("email"));
        assertEquals("keep-me", overview.previewData().rows().getFirst().get("note"));

        TableMaskColumnState phone = overview.columns().get(0);
        TableMaskColumnState email = overview.columns().get(1);
        TableMaskColumnState note = overview.columns().get(2);

        assertEquals(RuleOrigin.MANUAL, phone.ruleOrigin());
        assertEquals(MaskMode.ALLOW, phone.maskMode());
        assertNull(phone.matchedKeyword());

        assertEquals(RuleOrigin.AUTO, email.ruleOrigin());
        assertEquals(MaskMode.MASK_TEMPLATE, email.maskMode());
        assertEquals(SensitiveType.EMAIL, email.sensitiveType());
        assertEquals(MaskTemplate.EMAIL_BASIC, email.maskTemplate());
        assertEquals("email", email.matchedKeyword());

        assertEquals(RuleOrigin.DEFAULT_ALLOW, note.ruleOrigin());
        assertEquals(MaskMode.ALLOW, note.maskMode());
    }

    @Test
    void previewRemainsCompatibleWithOverviewPreviewData() throws Exception {
        StubRepository repository = new StubRepository();
        repository.rules = List.of(new MaskRule(1L, 42L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.ALLOW, null, null, null));

        StubAdapter adapter = new StubAdapter();
        adapter.columns = List.of(
                new ColumnMetadata("dbo", "users", "phone", "VARCHAR", 20, true, null),
                new ColumnMetadata("dbo", "users", "email", "VARCHAR", 100, true, null)
        );
        adapter.rows = List.of(sampleRow());

        MetadataService service = new MetadataService(repository, connectionService(adapter, repository));
        ConnectionDraft draft = sampleDraft();

        TableMaskOverview overview = service.loadTableMaskOverview(
                draft,
                "dbo",
                "users",
                3,
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                true
        );
        PreviewData preview = service.preview(
                draft,
                "dbo",
                "users",
                3,
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                true
        );

        assertEquals(overview.previewData(), preview);
    }

    @Test
    void loadTableMaskOverviewNormalizesPreviewRowsCaseInsensitively() throws Exception {
        StubRepository repository = new StubRepository();
        repository.rules = List.of(new MaskRule(1L, 42L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone_no", true, MaskMode.ALLOW, null, null, null));

        StubAdapter adapter = new StubAdapter();
        adapter.columns = List.of(
                new ColumnMetadata("dbo", "users", "id", "BIGINT", 20, false, null),
                new ColumnMetadata("dbo", "users", "phone_no", "VARCHAR", 20, true, null),
                new ColumnMetadata("dbo", "users", "email", "VARCHAR", 100, true, null)
        );
        adapter.rows = List.of(upperCaseSampleRow());

        MetadataService service = new MetadataService(repository, connectionService(adapter, repository));
        ConnectionDraft draft = sampleDraft();

        TableMaskOverview overview = service.loadTableMaskOverview(
                draft,
                "dbo",
                "users",
                3,
                settings(Map.of(
                        SensitiveType.PHONE, List.of("phone"),
                        SensitiveType.EMAIL, List.of("email")
                )),
                true
        );

        Map<String, Object> firstRow = overview.previewData().rows().getFirst();
        assertEquals(List.of("id", "phone_no", "email"), overview.previewData().columns());
        assertEquals(1001L, firstRow.get("id"));
        assertEquals("13800006124", firstRow.get("phone_no"));
        assertEquals("85****7@e******.com", firstRow.get("email"));
        assertEquals(3, firstRow.size());

        assertEquals(1001L, overview.columns().get(0).sampleMaskedValue());
        assertEquals("13800006124", overview.columns().get(1).sampleMaskedValue());
        assertEquals("85****7@e******.com", overview.columns().get(2).sampleMaskedValue());
    }

    @Test
    void sqlServerCatalogAwareOverviewUsesCatalogScopedDraft() throws Exception {
        StubRepository repository = new StubRepository();
        StubAdapter adapter = new StubAdapter(DbType.SQL_SERVER);
        adapter.columns = List.of(new ColumnMetadata("dbo", "users", "name", "VARCHAR", 20, true, null));
        adapter.rows = List.of(Map.of("name", "Alice"));

        MetadataService service = new MetadataService(repository, connectionService(DbType.SQL_SERVER, adapter, repository));
        ConnectionDraft draft = new ConnectionDraft(
                42L,
                "demo-sqlserver",
                DbType.SQL_SERVER,
                "127.0.0.1",
                1433,
                null,
                "dbo",
                "dbmcp",
                "secret",
                null,
                true
        );

        TableMaskOverview overview = service.loadTableMaskOverview(
                draft,
                "appdb",
                "dbo",
                "users",
                3,
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                false
        );

        assertEquals("appdb", overview.catalogName());
        assertEquals("appdb", adapter.lastCatalogName);
        assertEquals("appdb", adapter.lastDraftDatabaseName);
        assertEquals("dbo", adapter.lastSchemaName);
        assertEquals("users", adapter.lastTableName);
    }

    private ConnectionDraft sampleDraft() {
        return new ConnectionDraft(
                42L,
                "demo",
                DbType.MYSQL,
                "127.0.0.1",
                3306,
                "crm",
                "dbo",
                "dbmcp",
                "secret",
                null,
                true
        );
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType) {
        EnumMap<SensitiveType, String> groupedText = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            groupedText.put(type, String.join("\n", keywordsByType.getOrDefault(type, List.of())));
        }
        return SensitiveColumnSettings.fromGroupedText(groupedText, "");
    }

    private ConnectionService connectionService(StubAdapter adapter, StubRepository repository) throws Exception {
        return connectionService(DbType.MYSQL, adapter, repository);
    }

    private ConnectionService connectionService(DbType dbType, StubAdapter adapter, StubRepository repository) throws Exception {
        DatabaseAdapterFactory factory = new DatabaseAdapterFactory();
        Field adaptersField = DatabaseAdapterFactory.class.getDeclaredField("adapters");
        adaptersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<DbType, DatabaseAdapter> adapters = (Map<DbType, DatabaseAdapter>) adaptersField.get(factory);
        adapters.put(dbType, adapter);
        return new ConnectionService(factory, repository);
    }

    private Map<String, Object> sampleRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("phone", "13800006124");
        row.put("email", "8573217@example.com");
        row.put("note", "keep-me");
        return row;
    }

    private Map<String, Object> upperCaseSampleRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", 1001L);
        row.put("PHONE_NO", "13800006124");
        row.put("EMAIL", "8573217@example.com");
        return row;
    }

    private static final class StubRepository implements ProfileRepository {
        private List<MaskRule> rules = List.of();

        @Override
        public void initialize() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ConnectionProfile> findProfiles() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ConnectionProfile> findProfile(long id) {
            throw new UnsupportedOperationException();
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
        public List<MaskRule> findRules(long profileId) {
            return rules;
        }

        @Override
        public long saveRule(MaskRule rule) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteRule(long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public cn.dbmcp.config.AppSettings loadAppSettings(String defaultMavenCommand) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void saveAppSettings(cn.dbmcp.config.AppSettings settings) {
            throw new UnsupportedOperationException();
        }

        @Override
        public SensitiveColumnSettings loadSensitiveColumnSettings() {
            return SensitiveColumnSettings.defaults();
        }

        @Override
        public void saveSensitiveColumnSettings(SensitiveColumnSettings settings) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean loadAutoSensitiveMaskEnabled(long profileId) {
            return false;
        }

        @Override
        public void saveAutoSensitiveMaskEnabled(long profileId, boolean enabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean loadMcpWriteEnabled(long profileId) {
            return false;
        }

        @Override
        public void saveMcpWriteEnabled(long profileId, boolean enabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long saveMcpWriteAudit(cn.dbmcp.core.model.McpWriteAudit audit) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class StubAdapter implements DatabaseAdapter {
        private final DbType type;
        private List<ColumnMetadata> columns = List.of();
        private List<Map<String, Object>> rows = List.of();
        private String lastCatalogName;
        private String lastDraftDatabaseName;
        private String lastSchemaName;
        private String lastTableName;

        private StubAdapter() {
            this(DbType.MYSQL);
        }

        private StubAdapter(DbType type) {
            this.type = type;
        }

        @Override
        public DbType type() {
            return type;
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
        public List<TableMetadata> loadTables(ConnectionDraft draft, String catalogName, String schemaName) {
            lastCatalogName = catalogName;
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            return List.of(new TableMetadata(schemaName, "users", "TABLE", null));
        }

        @Override
        public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) {
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            return List.of(new TableMetadata(schemaName, "users", "TABLE", null));
        }

        @Override
        public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String catalogName, String schemaName, String tableName) {
            lastCatalogName = catalogName;
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            lastTableName = tableName;
            return columns;
        }

        @Override
        public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) {
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            lastTableName = tableName;
            return columns;
        }

        @Override
        public List<Map<String, Object>> previewRows(ConnectionDraft draft, String catalogName, String schemaName, String tableName, int limit) {
            lastCatalogName = catalogName;
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            lastTableName = tableName;
            return rows;
        }

        @Override
        public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) {
            lastDraftDatabaseName = draft.databaseName();
            lastSchemaName = schemaName;
            lastTableName = tableName;
            return rows;
        }
    }
}
