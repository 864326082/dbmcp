package cn.dbmcp.core.store;

import cn.dbmcp.config.AppSettings;
import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.McpQueryAudit;
import cn.dbmcp.core.model.McpWriteAudit;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.SqlStatementClass;
import cn.dbmcp.core.service.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SQLiteProfileRepositoryTest {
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
    void deleteConnectionAlsoDeletesMaskRules() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-main", "secret"));
        repository.saveRule(new MaskRule(
                null,
                profileId,
                MaskScopeType.COLUMN,
                "crm",
                "dbo",
                "users",
                "phone",
                true,
                MaskMode.MASK_TEMPLATE,
                null,
                MaskTemplate.PHONE_CN,
                null
        ));

        repository.deleteConnection(profileId);

        assertTrue(repository.findProfile(profileId).isEmpty());
        assertTrue(repository.findRules(profileId).isEmpty());
    }

    @Test
    void saveRuleRoundTripsMaskTemplate() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-template", "secret"));

        long ruleId = repository.saveRule(new MaskRule(
                null,
                profileId,
                MaskScopeType.COLUMN,
                "crm",
                "dbo",
                "users",
                "phone",
                true,
                MaskMode.MASK_TEMPLATE,
                null,
                MaskTemplate.PHONE_CN,
                "template rule"
        ));

        MaskRule loaded = repository.findRules(profileId).stream()
                .filter(rule -> rule.id() == ruleId)
                .findFirst()
                .orElseThrow();

        assertEquals(MaskMode.MASK_TEMPLATE, loaded.maskMode());
        assertEquals(MaskTemplate.PHONE_CN, loaded.maskTemplate());
        assertEquals("template rule", loaded.notes());
    }

    @Test
    void saveAutoSensitiveMaskEnabledCanBeReadBack() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-sensitive", "secret"));

        assertFalse(repository.loadAutoSensitiveMaskEnabled(profileId));

        repository.saveAutoSensitiveMaskEnabled(profileId, true);

        assertTrue(repository.loadAutoSensitiveMaskEnabled(profileId));
    }

    @Test
    void deleteConnectionAlsoDeletesAutoSensitiveMaskConfig() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-sensitive-cascade", "secret"));
        repository.saveAutoSensitiveMaskEnabled(profileId, true);

        repository.deleteConnection(profileId);

        assertTrue(repository.findProfile(profileId).isEmpty());
        assertFalse(hasAutoSensitiveMaskConfig(profileId));
    }

    @Test
    void saveMcpWriteEnabledCanBeReadBack() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-mcp-write", "secret"));

        assertFalse(repository.loadMcpWriteEnabled(profileId));

        repository.saveMcpWriteEnabled(profileId, true);

        assertTrue(repository.loadMcpWriteEnabled(profileId));
    }

    @Test
    void saveMcpQueryEnabledCanBeReadBack() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-mcp-query", "secret"));

        assertFalse(repository.loadMcpQueryEnabled(profileId));

        repository.saveMcpQueryEnabled(profileId, true);

        assertTrue(repository.loadMcpQueryEnabled(profileId));
    }

    @Test
    void deleteConnectionAlsoDeletesMcpWriteConfig() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-mcp-write-cascade", "secret"));
        repository.saveMcpWriteEnabled(profileId, true);

        repository.deleteConnection(profileId);

        assertTrue(repository.findProfile(profileId).isEmpty());
        assertFalse(hasMcpWriteConfig(profileId));
    }

    @Test
    void sensitiveColumnSettingsRoundTripThroughAppSettings() throws Exception {
        repository.saveSensitiveColumnSettings(settings(
                Map.of(
                        SensitiveType.EMAIL, List.of("email", "mail"),
                        SensitiveType.PHONE, List.of("phone"),
                        SensitiveType.WECHAT, List.of("wechat_id")
                ),
                Map.of(SensitiveType.NAME, true),
                Map.of(SensitiveType.NAME, List.of("table=BIZ_*;column=name"))
        ));

        SensitiveColumnSettings loaded = repository.loadSensitiveColumnSettings();

        assertEquals(List.of("email", "mail"), loaded.keywords(SensitiveType.EMAIL));
        assertEquals(List.of("phone"), loaded.keywords(SensitiveType.PHONE));
        assertEquals(List.of("wechat_id"), loaded.keywords(SensitiveType.WECHAT));
        assertTrue(loaded.isScopedOnly(SensitiveType.NAME));
        assertEquals(
                List.of("table=BIZ_*;column=name"),
                loaded.scopeRules(SensitiveType.NAME).stream().map(rule -> rule.toExpression()).toList()
        );
        assertTrue(loaded.uncategorizedKeywords().isEmpty());
    }

    @Test
    void legacyFlatSensitiveSettingsAreMigratedAndUnknownKeywordsPreserved() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO app_settings (setting_key, setting_value) VALUES (?, ?)
                     ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                     """)) {
            upsertSetting(statement, "sensitive.column.keywords", "email\nphone\nmysteryAlias");
        }

        SensitiveColumnSettings loaded = repository.loadSensitiveColumnSettings();

        assertEquals(List.of("email"), loaded.keywords(SensitiveType.EMAIL));
        assertEquals(List.of("phone"), loaded.keywords(SensitiveType.PHONE));
        assertEquals(List.of("mysteryAlias"), loaded.uncategorizedKeywords());
    }

    @Test
    void groupedSensitiveSettingsWithoutScopeKeysLoadDefaultScopeRules() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO app_settings (setting_key, setting_value) VALUES (?, ?)
                     ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                     """)) {
            upsertSetting(statement, "sensitive.column.category_keywords",
                    "{\"PHONE\":[],\"EMAIL\":[\"email\"],\"ID_CARD\":[],\"QQ\":[],\"WECHAT\":[],\"ADDRESS\":[],\"NAME\":[\"name\"],\"PASSWORD\":[],\"ACCOUNT_ID\":[]}");
        }

        SensitiveColumnSettings loaded = repository.loadSensitiveColumnSettings();

        assertTrue(loaded.isScopedOnly(SensitiveType.NAME));
        assertEquals(
                List.of("table=BIZ_*;column=name", "table=SYS_USER;column=name"),
                loaded.scopeRules(SensitiveType.NAME).stream().map(rule -> rule.toExpression()).toList()
        );
    }

    @Test
    void saveAppSettingsCanClearActiveProfileId() throws Exception {
        repository.saveAppSettings(new AppSettings("mvn", 50, 123L));
        repository.saveAppSettings(new AppSettings("mvnw", 30, null));

        AppSettings loaded = repository.loadAppSettings("fallback");

        assertEquals("mvnw", loaded.mavenCommand());
        assertEquals(30, loaded.previewLimit());
        assertNull(loaded.activeProfileId());
    }

    @Test
    void saveAppSettingsRoundTripsShowSystemObjects() throws Exception {
        repository.saveAppSettings(new AppSettings("mvn", 50, 123L, true));

        AppSettings loaded = repository.loadAppSettings("fallback");

        assertEquals("mvn", loaded.mavenCommand());
        assertEquals(50, loaded.previewLimit());
        assertEquals(123L, loaded.activeProfileId());
        assertTrue(loaded.showSystemObjects());
    }

    @Test
    void saveAppSettingsRoundTripsMcpWriteEnabled() throws Exception {
        repository.saveAppSettings(new AppSettings("mvn", 50, 123L, true, true));

        AppSettings loaded = repository.loadAppSettings("fallback");

        assertEquals("mvn", loaded.mavenCommand());
        assertEquals(50, loaded.previewLimit());
        assertEquals(123L, loaded.activeProfileId());
        assertTrue(loaded.showSystemObjects());
        assertTrue(loaded.mcpWriteEnabled());
    }

    @Test
    void saveAppSettingsRoundTripsMcpQueryLimits() throws Exception {
        AppSettings settings = new AppSettings(
                "mvn",
                50,
                123L,
                true,
                true,
                true,
                500,
                20,
                2L * 1024 * 1024
        );
        repository.saveAppSettings(settings);

        AppSettings loaded = repository.loadAppSettings("fallback");

        assertTrue(loaded.mcpQueryEnabled());
        assertEquals(new QueryLimits(500, 20, 2L * 1024 * 1024), loaded.mcpQueryLimits());
    }

    @Test
    void saveMcpWriteAuditStoresOnlyMetadata() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-audit", "secret"));

        long auditId = repository.saveMcpWriteAudit(new McpWriteAudit(
                null,
                profileId,
                DbType.MYSQL,
                SqlStatementClass.DDL,
                "ALTER",
                true,
                true,
                "hash-123",
                false,
                null,
                "syntax error"
        ));

        assertTrue(auditId > 0);
        assertEquals(List.of(
                        "id",
                        "profile_id",
                        "db_type",
                        "statement_class",
                        "statement_type",
                        "destructive",
                        "confirmed_by_client",
                        "statement_hash",
                        "success",
                        "update_count",
                        "error_message",
                        "created_at"
                ),
                auditTableColumns());

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT statement_hash, success, confirmed_by_client, error_message
                     FROM mcp_write_audit
                     WHERE id = ?
                     """)) {
            statement.setLong(1, auditId);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                assertEquals("hash-123", resultSet.getString("statement_hash"));
                assertEquals(0, resultSet.getInt("success"));
                assertEquals(1, resultSet.getInt("confirmed_by_client"));
                assertEquals("syntax error", resultSet.getString("error_message"));
            }
        }
    }

    @Test
    void saveMcpQueryAuditStoresOnlyMetadata() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-query-audit", "secret"));

        long auditId = repository.saveMcpQueryAudit(new McpQueryAudit(
                null,
                profileId,
                DbType.MYSQL,
                "SELECT",
                "query-hash",
                true,
                3,
                false,
                12L,
                null
        ));

        assertTrue(auditId > 0);
        assertEquals(List.of(
                        "id",
                        "profile_id",
                        "db_type",
                        "statement_type",
                        "statement_hash",
                        "success",
                        "row_count",
                        "truncated",
                        "duration_ms",
                        "error_message",
                        "created_at"
                ), queryAuditTableColumns());

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT statement_hash, success, row_count, duration_ms, error_message
                     FROM mcp_query_audit
                     WHERE id = ?
                     """)) {
            statement.setLong(1, auditId);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertTrue(resultSet.next());
                assertEquals("query-hash", resultSet.getString("statement_hash"));
                assertEquals(1, resultSet.getInt("success"));
                assertEquals(3, resultSet.getInt("row_count"));
                assertEquals(12L, resultSet.getLong("duration_ms"));
                assertNull(resultSet.getString("error_message"));
            }
        }
    }

    @Test
    void updateConnectionPreservesExistingPasswordWhenBlank() throws Exception {
        long profileId = repository.saveConnection(sampleDraft(null, "demo-keep-password", "secret"));

        repository.saveConnection(new ConnectionDraft(
                profileId,
                "demo-keep-password",
                DbType.MYSQL,
                "db.internal",
                3307,
                "crm2",
                "dbo",
                "root",
                "",
                "sslMode=DISABLED",
                true
        ));

        ConnectionDraft loaded = repository.loadDraft(profileId);
        assertEquals("secret", loaded.password());
        assertEquals("db.internal", loaded.host());
        assertEquals(3307, loaded.port());
        assertEquals("crm2", loaded.databaseName());
    }

    @Test
    void updateMissingConnectionFailsFast() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                repository.saveConnection(sampleDraft(999L, "missing-profile", "secret")));

        assertTrue(error.getMessage() != null && !error.getMessage().isBlank());
    }

    @Test
    void malformedAppSettingsFallBackToSafeDefaults() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO app_settings (setting_key, setting_value) VALUES (?, ?)
                     ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                     """)) {
            upsertSetting(statement, "preview.limit", "oops");
            upsertSetting(statement, "active.profile.id", "bad-value");
        }

        AppSettings loaded = repository.loadAppSettings("mvn");

        assertEquals("mvn", loaded.mavenCommand());
        assertEquals(20, loaded.previewLimit());
        assertNull(loaded.activeProfileId());
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType) {
        return settings(keywordsByType, Map.of(), Map.of());
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType,
                                             Map<SensitiveType, Boolean> scopedOnlyTypes,
                                             Map<SensitiveType, List<String>> scopeRulesByType) {
        EnumMap<SensitiveType, String> groupedText = new EnumMap<>(SensitiveType.class);
        EnumMap<SensitiveType, String> scopeRulesText = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            groupedText.put(type, String.join("\n", keywordsByType.getOrDefault(type, List.of())));
            scopeRulesText.put(type, String.join("\n", scopeRulesByType.getOrDefault(type, List.of())));
        }
        return SensitiveColumnSettings.fromGroupedText(groupedText, "", scopedOnlyTypes, scopeRulesText);
    }

    private void upsertSetting(PreparedStatement statement, String key, String value) throws Exception {
        statement.setString(1, key);
        statement.setString(2, value);
        statement.executeUpdate();
        statement.clearParameters();
    }

    private boolean hasAutoSensitiveMaskConfig(long profileId) throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT 1
                     FROM profile_sensitive_mask_configs
                     WHERE profile_id = ?
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private boolean hasMcpWriteConfig(long profileId) throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT 1
                     FROM profile_mcp_configs
                     WHERE profile_id = ?
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private List<String> auditTableColumns() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("PRAGMA table_info(mcp_write_audit)");
             ResultSet resultSet = statement.executeQuery()) {
            List<String> columns = new java.util.ArrayList<>();
            while (resultSet.next()) {
                columns.add(resultSet.getString("name"));
            }
            return columns;
        }
    }

    private List<String> queryAuditTableColumns() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("PRAGMA table_info(mcp_query_audit)");
             ResultSet resultSet = statement.executeQuery()) {
            List<String> columns = new java.util.ArrayList<>();
            while (resultSet.next()) {
                columns.add(resultSet.getString("name"));
            }
            return columns;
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
}
