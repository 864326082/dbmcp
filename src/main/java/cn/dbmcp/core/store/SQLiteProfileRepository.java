package cn.dbmcp.core.store;

import cn.dbmcp.config.AppSettings;
import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.McpQueryAudit;
import cn.dbmcp.core.model.McpWriteAudit;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.service.CryptoService;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SQLiteProfileRepository implements ProfileRepository {
    private static final String SENSITIVE_GROUP_KEY = "sensitive.column.category_keywords";
    private static final String SENSITIVE_LEGACY_KEY = "sensitive.column.keywords";
    private static final String SENSITIVE_SCOPED_ONLY_TYPES_KEY = "sensitive.column.scoped_only_types";
    private static final String SENSITIVE_SCOPE_RULES_KEY = "sensitive.column.scope_rules";

    private final String jdbcUrl;
    private final CryptoService cryptoService;

    public SQLiteProfileRepository(Path databaseFile, CryptoService cryptoService) {
        this.jdbcUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();
        this.cryptoService = cryptoService;
    }

    @Override
    public void initialize() throws Exception {
        try (Connection connection = open();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS connection_profiles (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        name TEXT NOT NULL UNIQUE,
                        db_type TEXT NOT NULL,
                        host TEXT NOT NULL,
                        port INTEGER NOT NULL,
                        database_name TEXT,
                        schema_name TEXT,
                        username TEXT NOT NULL,
                        password_cipher TEXT NOT NULL,
                        extra_options TEXT,
                        active INTEGER NOT NULL DEFAULT 1,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS mask_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        profile_id INTEGER NOT NULL,
                        scope_type TEXT NOT NULL,
                        database_name TEXT,
                        schema_name TEXT,
                        table_name TEXT,
                        column_name TEXT,
                        visible INTEGER NOT NULL DEFAULT 0,
                        mask_mode TEXT NOT NULL,
                        replacement TEXT,
                        mask_template TEXT,
                        notes TEXT,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY(profile_id) REFERENCES connection_profiles(id) ON DELETE CASCADE
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS app_settings (
                        setting_key TEXT PRIMARY KEY,
                        setting_value TEXT NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS profile_sensitive_mask_configs (
                        profile_id INTEGER PRIMARY KEY,
                        auto_sensitive_mask_enabled INTEGER NOT NULL DEFAULT 0,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY(profile_id) REFERENCES connection_profiles(id) ON DELETE CASCADE
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS profile_mcp_configs (
                        profile_id INTEGER PRIMARY KEY,
                        mcp_write_enabled INTEGER NOT NULL DEFAULT 0,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY(profile_id) REFERENCES connection_profiles(id) ON DELETE CASCADE
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS mcp_write_audit (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        profile_id INTEGER NOT NULL,
                        db_type TEXT NOT NULL,
                        statement_class TEXT NOT NULL,
                        statement_type TEXT NOT NULL,
                        destructive INTEGER NOT NULL DEFAULT 0,
                        confirmed_by_client INTEGER NOT NULL DEFAULT 0,
                        statement_hash TEXT NOT NULL,
                        success INTEGER NOT NULL DEFAULT 0,
                        update_count INTEGER,
                        error_message TEXT,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY(profile_id) REFERENCES connection_profiles(id) ON DELETE CASCADE
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS mcp_query_audit (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        profile_id INTEGER NOT NULL,
                        db_type TEXT NOT NULL,
                        statement_type TEXT NOT NULL,
                        statement_hash TEXT NOT NULL,
                        success INTEGER NOT NULL DEFAULT 0,
                        row_count INTEGER,
                        truncated INTEGER NOT NULL DEFAULT 0,
                        duration_ms INTEGER NOT NULL DEFAULT 0,
                        error_message TEXT,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FOREIGN KEY(profile_id) REFERENCES connection_profiles(id) ON DELETE CASCADE
                    )
                    """);
            ensureColumnExists(connection, "mask_rules", "mask_template", "TEXT");
            ensureColumnExists(connection, "profile_mcp_configs", "mcp_query_enabled", "INTEGER NOT NULL DEFAULT 0");
        }
    }

    @Override
    public List<ConnectionProfile> findProfiles() throws Exception {
        List<ConnectionProfile> profiles = new ArrayList<>();
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT id, name, db_type, host, port, database_name, schema_name, username, password_cipher, extra_options, active
                     FROM connection_profiles
                     ORDER BY active DESC, name ASC
                     """);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                profiles.add(mapProfile(resultSet));
            }
        }
        return profiles;
    }

    @Override
    public Optional<ConnectionProfile> findProfile(long id) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT id, name, db_type, host, port, database_name, schema_name, username, password_cipher, extra_options, active
                     FROM connection_profiles
                     WHERE id = ?
                     """)) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(mapProfile(resultSet));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public ConnectionDraft loadDraft(long id) throws Exception {
        ConnectionProfile profile = requireProfile(id);
        return new ConnectionDraft(
                profile.id(),
                profile.name(),
                profile.dbType(),
                profile.host(),
                profile.port(),
                profile.databaseName(),
                profile.schemaName(),
                profile.username(),
                cryptoService.decrypt(profile.passwordCipher()),
                profile.extraOptions(),
                profile.active()
        );
    }

    @Override
    public long saveConnection(ConnectionDraft draft) throws Exception {
        try (Connection connection = open()) {
            if (draft.id() == null) {
                String passwordCipher = cryptoService.encrypt(draft.password());
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO connection_profiles (name, db_type, host, port, database_name, schema_name, username, password_cipher, extra_options, active, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    bindConnectionDraft(statement, draft, passwordCipher);
                    statement.executeUpdate();
                    try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                        if (generatedKeys.next()) {
                            return generatedKeys.getLong(1);
                        }
                    }
                }
            } else {
                ConnectionProfile existingProfile = requireProfile(draft.id());
                String passwordCipher = blankToNull(draft.password()) == null
                        ? existingProfile.passwordCipher()
                        : cryptoService.encrypt(draft.password());
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE connection_profiles
                        SET name = ?, db_type = ?, host = ?, port = ?, database_name = ?, schema_name = ?, username = ?, password_cipher = ?, extra_options = ?, active = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ?
                        """)) {
                    bindConnectionDraft(statement, draft, passwordCipher);
                    statement.setLong(11, draft.id());
                    int updatedRows = statement.executeUpdate();
                    if (updatedRows != 1) {
                        throw new IllegalArgumentException("未找到连接配置");
                    }
                    return draft.id();
                }
            }
        }
        throw new IllegalStateException("保存连接配置失败");
    }

    @Override
    public void deleteConnection(long id) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM connection_profiles WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    @Override
    public List<MaskRule> findRules(long profileId) throws Exception {
        List<MaskRule> rules = new ArrayList<>();
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT id, profile_id, scope_type, database_name, schema_name, table_name, column_name, visible, mask_mode, replacement, mask_template, notes
                     FROM mask_rules
                     WHERE profile_id = ?
                     ORDER BY id ASC
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rules.add(mapRule(resultSet));
                }
            }
        }
        return rules;
    }

    @Override
    public long saveRule(MaskRule rule) throws Exception {
        try (Connection connection = open()) {
            if (rule.id() == null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO mask_rules (profile_id, scope_type, database_name, schema_name, table_name, column_name, visible, mask_mode, replacement, mask_template, notes, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                        """, Statement.RETURN_GENERATED_KEYS)) {
                    bindRule(statement, rule);
                    statement.executeUpdate();
                    try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                        if (generatedKeys.next()) {
                            return generatedKeys.getLong(1);
                        }
                    }
                }
            } else {
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE mask_rules
                        SET profile_id = ?, scope_type = ?, database_name = ?, schema_name = ?, table_name = ?, column_name = ?, visible = ?, mask_mode = ?, replacement = ?, mask_template = ?, notes = ?, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ?
                        """)) {
                    bindRule(statement, rule);
                    statement.setLong(12, rule.id());
                    int updatedRows = statement.executeUpdate();
                    if (updatedRows != 1) {
                        throw new IllegalArgumentException("未找到脱敏规则");
                    }
                    return rule.id();
                }
            }
        }
        throw new IllegalStateException("保存脱敏规则失败");
    }

    @Override
    public void deleteRule(long id) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM mask_rules WHERE id = ?")) {
            statement.setLong(1, id);
            statement.executeUpdate();
        }
    }

    @Override
    public AppSettings loadAppSettings(String defaultMavenCommand) throws Exception {
        AppSettings defaults = AppSettings.defaults(defaultMavenCommand);
        String mavenCommand = defaults.mavenCommand();
        int previewLimit = defaults.previewLimit();
        Long activeProfileId = defaults.activeProfileId();
        boolean showSystemObjects = defaults.showSystemObjects();
        boolean mcpWriteEnabled = defaults.mcpWriteEnabled();
        boolean mcpQueryEnabled = defaults.mcpQueryEnabled();
        int mcpQueryMaxRows = defaults.mcpQueryMaxRows();
        int mcpQueryTimeoutSeconds = defaults.mcpQueryTimeoutSeconds();
        long mcpQueryMaxResultBytes = defaults.mcpQueryMaxResultBytes();
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("SELECT setting_key, setting_value FROM app_settings");
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                String key = resultSet.getString(1);
                String value = resultSet.getString(2);
                if ("maven.command".equals(key)) {
                    mavenCommand = value;
                } else if ("preview.limit".equals(key)) {
                    previewLimit = parseIntSetting(value, defaults.previewLimit());
                } else if ("active.profile.id".equals(key)) {
                    activeProfileId = parseLongSetting(value);
                } else if ("navigation.show_system_objects".equals(key)) {
                    showSystemObjects = Boolean.parseBoolean(value);
                } else if ("mcp.write.enabled".equals(key)) {
                    mcpWriteEnabled = Boolean.parseBoolean(value);
                } else if ("mcp.query.enabled".equals(key)) {
                    mcpQueryEnabled = Boolean.parseBoolean(value);
                } else if ("mcp.query.max.rows".equals(key)) {
                    mcpQueryMaxRows = parseIntSetting(value, defaults.mcpQueryMaxRows());
                } else if ("mcp.query.timeout.seconds".equals(key)) {
                    mcpQueryTimeoutSeconds = parseIntSetting(value, defaults.mcpQueryTimeoutSeconds());
                } else if ("mcp.query.max.result.bytes".equals(key)) {
                    mcpQueryMaxResultBytes = parseLongSetting(value, defaults.mcpQueryMaxResultBytes());
                }
            }
        }
        QueryLimits safeLimits;
        try {
            safeLimits = new QueryLimits(mcpQueryMaxRows, mcpQueryTimeoutSeconds, mcpQueryMaxResultBytes).clampToProductLimits();
        } catch (IllegalArgumentException ex) {
            safeLimits = QueryLimits.defaults();
        }
        return new AppSettings(
                mavenCommand,
                previewLimit,
                activeProfileId,
                showSystemObjects,
                mcpWriteEnabled,
                mcpQueryEnabled,
                safeLimits.maxRows(),
                safeLimits.timeoutSeconds(),
                safeLimits.maxResultBytes()
        );
    }

    @Override
    public void saveAppSettings(AppSettings settings) throws Exception {
        try (Connection connection = open()) {
            upsertSetting(connection, "maven.command", settings.mavenCommand());
            upsertSetting(connection, "preview.limit", String.valueOf(settings.previewLimit()));
            upsertSetting(connection, "navigation.show_system_objects", String.valueOf(settings.showSystemObjects()));
            upsertSetting(connection, "mcp.write.enabled", String.valueOf(settings.mcpWriteEnabled()));
            upsertSetting(connection, "mcp.query.enabled", String.valueOf(settings.mcpQueryEnabled()));
            QueryLimits safeLimits = settings.mcpQueryLimits();
            upsertSetting(connection, "mcp.query.max.rows", String.valueOf(safeLimits.maxRows()));
            upsertSetting(connection, "mcp.query.timeout.seconds", String.valueOf(safeLimits.timeoutSeconds()));
            upsertSetting(connection, "mcp.query.max.result.bytes", String.valueOf(safeLimits.maxResultBytes()));
            if (settings.activeProfileId() != null) {
                upsertSetting(connection, "active.profile.id", String.valueOf(settings.activeProfileId()));
            } else {
                deleteSetting(connection, "active.profile.id");
            }
        }
    }

    @Override
    public SensitiveColumnSettings loadSensitiveColumnSettings() throws Exception {
        try (Connection connection = open()) {
            String groupedSettings = loadSetting(connection, SENSITIVE_GROUP_KEY);
            String scopedOnlyTypes = loadSetting(connection, SENSITIVE_SCOPED_ONLY_TYPES_KEY);
            String scopeRules = loadSetting(connection, SENSITIVE_SCOPE_RULES_KEY);
            SensitiveColumnSettings defaults = SensitiveColumnSettings.defaults();
            if (groupedSettings != null) {
                SensitiveColumnSettings base = SensitiveColumnSettings.fromStoredValue(groupedSettings);
                return base.withScopeConfiguration(
                        scopedOnlyTypes == null ? defaults.scopedOnlyTypes() : SensitiveColumnSettings.scopedOnlyTypesFromStoredValue(scopedOnlyTypes),
                        scopeRules == null ? defaults.scopeRulesByType() : SensitiveColumnSettings.scopeRulesFromStoredValue(scopeRules)
                );
            }
            String legacySettings = loadSetting(connection, SENSITIVE_LEGACY_KEY);
            if (legacySettings != null) {
                SensitiveColumnSettings base = SensitiveColumnSettings.fromStoredValue(legacySettings);
                return base.withScopeConfiguration(
                        scopedOnlyTypes == null ? defaults.scopedOnlyTypes() : SensitiveColumnSettings.scopedOnlyTypesFromStoredValue(scopedOnlyTypes),
                        scopeRules == null ? defaults.scopeRulesByType() : SensitiveColumnSettings.scopeRulesFromStoredValue(scopeRules)
                );
            }
            if (scopedOnlyTypes != null || scopeRules != null) {
                return defaults.withScopeConfiguration(
                        scopedOnlyTypes == null ? defaults.scopedOnlyTypes() : SensitiveColumnSettings.scopedOnlyTypesFromStoredValue(scopedOnlyTypes),
                        scopeRules == null ? defaults.scopeRulesByType() : SensitiveColumnSettings.scopeRulesFromStoredValue(scopeRules)
                );
            }
        }
        return SensitiveColumnSettings.defaults();
    }

    @Override
    public void saveSensitiveColumnSettings(SensitiveColumnSettings settings) throws Exception {
        try (Connection connection = open()) {
            settings.validateForSave();
            upsertSetting(connection, SENSITIVE_GROUP_KEY, settings.toStoredValue());
            upsertSetting(connection, SENSITIVE_SCOPED_ONLY_TYPES_KEY, settings.toStoredScopedOnlyTypesValue());
            upsertSetting(connection, SENSITIVE_SCOPE_RULES_KEY, settings.toStoredScopeRulesValue());
            deleteSetting(connection, SENSITIVE_LEGACY_KEY);
        }
    }

    @Override
    public boolean loadAutoSensitiveMaskEnabled(long profileId) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT auto_sensitive_mask_enabled
                     FROM profile_sensitive_mask_configs
                     WHERE profile_id = ?
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt(1) != 0;
            }
        }
    }

    @Override
    public void saveAutoSensitiveMaskEnabled(long profileId, boolean enabled) throws Exception {
        requireProfile(profileId);
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO profile_sensitive_mask_configs (profile_id, auto_sensitive_mask_enabled, updated_at)
                     VALUES (?, ?, CURRENT_TIMESTAMP)
                     ON CONFLICT(profile_id) DO UPDATE
                     SET auto_sensitive_mask_enabled = excluded.auto_sensitive_mask_enabled,
                         updated_at = CURRENT_TIMESTAMP
                     """)) {
            statement.setLong(1, profileId);
            statement.setInt(2, enabled ? 1 : 0);
            statement.executeUpdate();
        }
    }

    @Override
    public boolean loadMcpWriteEnabled(long profileId) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT mcp_write_enabled
                     FROM profile_mcp_configs
                     WHERE profile_id = ?
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt(1) != 0;
            }
        }
    }

    @Override
    public void saveMcpWriteEnabled(long profileId, boolean enabled) throws Exception {
        requireProfile(profileId);
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO profile_mcp_configs (profile_id, mcp_write_enabled, updated_at)
                     VALUES (?, ?, CURRENT_TIMESTAMP)
                     ON CONFLICT(profile_id) DO UPDATE
                     SET mcp_write_enabled = excluded.mcp_write_enabled,
                         updated_at = CURRENT_TIMESTAMP
                     """)) {
            statement.setLong(1, profileId);
            statement.setInt(2, enabled ? 1 : 0);
            statement.executeUpdate();
        }
    }

    @Override
    public boolean loadMcpQueryEnabled(long profileId) throws Exception {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT mcp_query_enabled
                     FROM profile_mcp_configs
                     WHERE profile_id = ?
                     """)) {
            statement.setLong(1, profileId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() && resultSet.getInt(1) != 0;
            }
        }
    }

    @Override
    public void saveMcpQueryEnabled(long profileId, boolean enabled) throws Exception {
        requireProfile(profileId);
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO profile_mcp_configs (profile_id, mcp_query_enabled, updated_at)
                     VALUES (?, ?, CURRENT_TIMESTAMP)
                     ON CONFLICT(profile_id) DO UPDATE
                     SET mcp_query_enabled = excluded.mcp_query_enabled,
                         updated_at = CURRENT_TIMESTAMP
                     """)) {
            statement.setLong(1, profileId);
            statement.setInt(2, enabled ? 1 : 0);
            statement.executeUpdate();
        }
    }

    @Override
    public long saveMcpWriteAudit(McpWriteAudit audit) throws Exception {
        requireProfile(audit.profileId());
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO mcp_write_audit (
                         profile_id,
                         db_type,
                         statement_class,
                         statement_type,
                         destructive,
                         confirmed_by_client,
                         statement_hash,
                         success,
                         update_count,
                         error_message
                     )
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, audit.profileId());
            statement.setString(2, audit.dbType().name());
            statement.setString(3, audit.statementClass().name());
            statement.setString(4, audit.statementType());
            statement.setInt(5, audit.destructive() ? 1 : 0);
            statement.setInt(6, audit.confirmedByClient() ? 1 : 0);
            statement.setString(7, audit.statementHash());
            statement.setInt(8, audit.success() ? 1 : 0);
            if (audit.updateCount() == null) {
                statement.setNull(9, java.sql.Types.INTEGER);
            } else {
                statement.setInt(9, audit.updateCount());
            }
            statement.setString(10, blankToNull(audit.errorMessage()));
            statement.executeUpdate();
            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return generatedKeys.getLong(1);
                }
            }
        }
        throw new IllegalStateException("保存 MCP 写入审计失败");
    }

    @Override
    public long saveMcpQueryAudit(McpQueryAudit audit) throws Exception {
        requireProfile(audit.profileId());
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO mcp_query_audit (
                         profile_id,
                         db_type,
                         statement_type,
                         statement_hash,
                         success,
                         row_count,
                         truncated,
                         duration_ms,
                         error_message
                     )
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, audit.profileId());
            statement.setString(2, audit.dbType().name());
            statement.setString(3, blankToNull(audit.statementType()) == null ? "UNKNOWN" : audit.statementType());
            statement.setString(4, blankToNull(audit.statementHash()) == null ? "" : audit.statementHash());
            statement.setInt(5, audit.success() ? 1 : 0);
            if (audit.rowCount() == null) {
                statement.setNull(6, java.sql.Types.INTEGER);
            } else {
                statement.setInt(6, audit.rowCount());
            }
            statement.setInt(7, audit.truncated() ? 1 : 0);
            statement.setLong(8, Math.max(0L, audit.durationMillis()));
            statement.setString(9, blankToNull(audit.errorMessage()));
            statement.executeUpdate();
            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    return generatedKeys.getLong(1);
                }
            }
        }
        throw new IllegalStateException("保存 MCP 查询审计失败");
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    private void upsertSetting(Connection connection, String key, String value) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO app_settings (setting_key, setting_value) VALUES (?, ?)
                ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                """)) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    private String loadSetting(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT setting_value
                FROM app_settings
                WHERE setting_key = ?
                """)) {
            statement.setString(1, key);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString(1) : null;
            }
        }
    }

    private void ensureColumnExists(Connection connection, String tableName, String columnName, String definition) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (resultSet.next()) {
                if (columnName.equalsIgnoreCase(resultSet.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + tableName + " ADD COLUMN " + columnName + " " + definition);
        }
    }

    private void deleteSetting(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM app_settings WHERE setting_key = ?")) {
            statement.setString(1, key);
            statement.executeUpdate();
        }
    }

    private ConnectionProfile requireProfile(long id) throws Exception {
        return findProfile(id).orElseThrow(() -> new IllegalArgumentException("未找到连接配置"));
    }

    private int parseIntSetting(String value, int fallback) {
        if (blankToNull(value) == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private long parseLongSetting(String value, long fallback) {
        if (blankToNull(value) == null) {
            return fallback;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private Long parseLongSetting(String value) {
        if (blankToNull(value) == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private ConnectionProfile mapProfile(ResultSet resultSet) throws SQLException {
        return new ConnectionProfile(
                resultSet.getLong("id"),
                resultSet.getString("name"),
                DbType.valueOf(resultSet.getString("db_type")),
                resultSet.getString("host"),
                resultSet.getInt("port"),
                resultSet.getString("database_name"),
                resultSet.getString("schema_name"),
                resultSet.getString("username"),
                resultSet.getString("password_cipher"),
                resultSet.getString("extra_options"),
                resultSet.getInt("active") != 0
        );
    }

    private MaskRule mapRule(ResultSet resultSet) throws SQLException {
        return new MaskRule(
                resultSet.getLong("id"),
                resultSet.getLong("profile_id"),
                MaskScopeType.valueOf(resultSet.getString("scope_type")),
                resultSet.getString("database_name"),
                resultSet.getString("schema_name"),
                resultSet.getString("table_name"),
                resultSet.getString("column_name"),
                resultSet.getInt("visible") != 0,
                MaskMode.valueOf(resultSet.getString("mask_mode")),
                resultSet.getString("replacement"),
                parseMaskTemplate(resultSet.getString("mask_template")),
                resultSet.getString("notes")
        );
    }

    private void bindConnectionDraft(PreparedStatement statement, ConnectionDraft draft, String passwordCipher) throws SQLException {
        statement.setString(1, draft.name());
        statement.setString(2, draft.dbType().name());
        statement.setString(3, draft.host());
        statement.setInt(4, draft.port());
        statement.setString(5, blankToNull(draft.databaseName()));
        statement.setString(6, blankToNull(draft.schemaName()));
        statement.setString(7, draft.username() == null ? "" : draft.username());
        statement.setString(8, passwordCipher);
        statement.setString(9, blankToNull(draft.extraOptions()));
        statement.setInt(10, draft.active() ? 1 : 0);
    }

    private void bindRule(PreparedStatement statement, MaskRule rule) throws SQLException {
        statement.setLong(1, rule.profileId());
        statement.setString(2, rule.scopeType().name());
        statement.setString(3, blankToNull(rule.databaseName()));
        statement.setString(4, blankToNull(rule.schemaName()));
        statement.setString(5, blankToNull(rule.tableName()));
        statement.setString(6, blankToNull(rule.columnName()));
        statement.setInt(7, rule.visible() ? 1 : 0);
        statement.setString(8, rule.maskMode().name());
        statement.setString(9, blankToNull(rule.replacement()));
        statement.setString(10, rule.maskTemplate() == null ? null : rule.maskTemplate().name());
        statement.setString(11, blankToNull(rule.notes()));
    }

    private MaskTemplate parseMaskTemplate(String value) {
        String normalized = blankToNull(value);
        return normalized == null ? null : MaskTemplate.valueOf(normalized);
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
