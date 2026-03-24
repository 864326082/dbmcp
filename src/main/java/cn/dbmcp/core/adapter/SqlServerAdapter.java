package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.TableMetadata;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

public final class SqlServerAdapter extends AbstractJdbcAdapter {
    @Override
    public DbType type() {
        return DbType.SQL_SERVER;
    }

    @Override
    protected String driverClassName() {
        return type().driverClassName();
    }

    @Override
    protected String buildJdbcUrl(ConnectionDraft draft) {
        StringBuilder url = new StringBuilder("jdbc:sqlserver://");
        url.append(draft.host()).append(":").append(draft.port());
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            url.append(";databaseName=").append(draft.databaseName().trim());
        }
        return url.toString();
    }

    @Override
    protected Properties buildProperties(ConnectionDraft draft) {
        Properties properties = super.buildProperties(draft);
        properties.putIfAbsent("encrypt", "false");
        properties.putIfAbsent("trustServerCertificate", "true");
        properties.putIfAbsent("loginTimeout", "10");
        return properties;
    }

    @Override
    public List<String> loadCatalogs(ConnectionDraft draft) throws Exception {
        String databaseName = trimToNull(draft.databaseName());
        if (databaseName != null) {
            return List.of(databaseName);
        }

        Set<String> catalogs = new LinkedHashSet<>(super.loadCatalogs(draft));
        if (!catalogs.isEmpty()) {
            return catalogs.stream()
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        }

        return withConnection(draft, connection -> {
            Set<String> discovered = new LinkedHashSet<>();
            String sql = """
                    SELECT name
                    FROM sys.databases
                    WHERE HAS_DBACCESS(name) = 1
                    ORDER BY name
                    """;
            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String name = trimToNull(resultSet.getString(1));
                    if (name != null) {
                        discovered.add(name);
                    }
                }
            }
            return discovered.stream()
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        });
    }

    @Override
    public List<TableMetadata> loadTables(Connection connection, String schemaName) throws SQLException {
        List<TableMetadata> tables = super.loadTables(connection, schemaName);
        if (!tables.isEmpty()) {
            return tables;
        }

        String namespace = babelfishNamespace(connection, schemaName);
        if (namespace == null) {
            return tables;
        }

        String sql = """
                SELECT TABLE_NAME AS table_name,
                       CASE WHEN TABLE_TYPE = 'VIEW' THEN 'VIEW' ELSE 'TABLE' END AS table_type
                FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = ?
                  AND TABLE_TYPE IN ('BASE TABLE', 'VIEW')
                ORDER BY TABLE_NAME
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, namespace);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String tableName = trimToNull(resultSet.getString("table_name"));
                    String tableType = trimToNull(resultSet.getString("table_type"));
                    if (tableName != null) {
                        tables.add(new TableMetadata(schemaName, tableName, tableType, null));
                    }
                }
            }
        }
        return tables;
    }

    @Override
    public List<ColumnMetadata> loadColumns(Connection connection, String schemaName, String tableName) throws SQLException {
        try {
            List<ColumnMetadata> columns = super.loadColumns(connection, schemaName, tableName);
            if (!columns.isEmpty()) {
                return columns;
            }
        } catch (SQLException ex) {
            if (!looksLikeBabelfishMetadataIssue(ex)) {
                throw ex;
            }
        }

        List<ColumnMetadata> columns = new ArrayList<>();
        String namespace = babelfishNamespace(connection, schemaName);
        if (namespace == null) {
            return columns;
        }

        String sql = """
                SELECT COLUMN_NAME AS column_name,
                       DATA_TYPE AS data_type,
                       IS_NULLABLE AS is_nullable
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = ?
                  AND TABLE_NAME = ?
                ORDER BY ORDINAL_POSITION
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, namespace);
            statement.setString(2, normalizeBabelfishRelationName(tableName));
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String columnName = trimToNull(resultSet.getString("column_name"));
                    String dataType = trimToNull(resultSet.getString("data_type"));
                    boolean nullable = "YES".equalsIgnoreCase(resultSet.getString("is_nullable"));
                    if (columnName != null) {
                        columns.add(new ColumnMetadata(schemaName, tableName, columnName, dataType, 0, nullable, null));
                    }
                }
            }
        }
        return columns;
    }

    static String toBabelfishNamespace(String catalogName, String schemaName) {
        if (catalogName == null || catalogName.isBlank() || schemaName == null || schemaName.isBlank()) {
            return null;
        }
        return (catalogName.trim() + "_" + schemaName.trim()).toLowerCase(Locale.ROOT);
    }

    private String babelfishNamespace(Connection connection, String schemaName) throws SQLException {
        return toBabelfishNamespace(connection.getCatalog(), schemaName);
    }

    private boolean looksLikeBabelfishMetadataIssue(SQLException ex) {
        String message = ex.getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains("structure of query does not match function result type");
    }

    private String normalizeBabelfishRelationName(String tableName) {
        if (tableName == null) {
            return null;
        }
        return tableName.trim().toLowerCase(Locale.ROOT);
    }
}
