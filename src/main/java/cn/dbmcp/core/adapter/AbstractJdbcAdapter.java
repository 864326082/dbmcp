package cn.dbmcp.core.adapter;

import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.QueryColumn;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

public abstract class AbstractJdbcAdapter implements DatabaseAdapter {
    public Connection open(ConnectionDraft draft) throws SQLException {
        ensureDriverLoaded();
        return DriverManager.getConnection(buildJdbcUrl(draft), buildProperties(draft));
    }

    @Override
    public String testConnection(ConnectionDraft draft) throws Exception {
        return withConnection(draft, connection -> {
            DatabaseMetaData metaData = connection.getMetaData();
            return metaData.getDatabaseProductName() + " " + metaData.getDatabaseProductVersion();
        });
    }

    @Override
    public List<String> loadCatalogs(ConnectionDraft draft) throws Exception {
        if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
            return List.of(draft.databaseName().trim());
        }
        return withConnection(draft, this::loadCatalogs);
    }

    @Override
    public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) throws Exception {
        return withConnection(draft, this::loadSchemas);
    }

    @Override
    public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) throws Exception {
        return loadTables(draft, null, schemaName);
    }

    @Override
    public List<TableMetadata> loadTables(ConnectionDraft draft, String catalogName, String schemaName) throws Exception {
        return withConnection(scopedDraft(draft, catalogName), connection -> loadTables(connection, schemaName));
    }

    @Override
    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) throws Exception {
        return loadColumns(draft, null, schemaName, tableName);
    }

    @Override
    public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String catalogName, String schemaName, String tableName) throws Exception {
        return withConnection(scopedDraft(draft, catalogName), connection -> loadColumns(connection, schemaName, tableName));
    }

    @Override
    public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) throws Exception {
        return previewRows(draft, null, schemaName, tableName, limit);
    }

    @Override
    public List<Map<String, Object>> previewRows(ConnectionDraft draft,
                                                 String catalogName,
                                                 String schemaName,
                                                 String tableName,
                                                 int limit) throws Exception {
        return withConnection(scopedDraft(draft, catalogName), connection -> previewRows(connection, schemaName, tableName, limit));
    }

    @Override
    public boolean supportsWriteSql() {
        return true;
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
        QueryLimits safeLimits = limits == null ? QueryLimits.defaults() : limits.clampToProductLimits();
        return withConnection(draft, connection -> executeReadQuery(connection, sql, parameters, safeLimits));
    }

    @Override
    public int executeWriteSql(ConnectionDraft draft, String sql) throws Exception {
        return withConnection(draft, connection -> {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                int updateCount = statement.executeUpdate(sql);
                connection.commit();
                return updateCount;
            } catch (Exception ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    ex.addSuppressed(rollbackError);
                }
                throw ex;
            } finally {
                try {
                    connection.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                    // Ignore close-time auto-commit reset failures.
                }
            }
        });
    }

    protected <T> T withConnection(ConnectionDraft draft, SqlWork<T> work) throws Exception {
        try (Connection connection = open(draft)) {
            return work.apply(connection);
        }
    }

    protected List<String> loadCatalogs(Connection connection) throws SQLException {
        Set<String> catalogs = new LinkedHashSet<>();
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet resultSet = metaData.getCatalogs()) {
            while (resultSet.next()) {
                String catalog = trimToNull(resultSet.getString(1));
                if (catalog != null) {
                    catalogs.add(catalog);
                }
            }
        }
        return catalogs.stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    protected List<SchemaMetadata> loadSchemas(Connection connection) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        List<SchemaMetadata> schemas = new ArrayList<>();
        try (ResultSet resultSet = metaData.getSchemas()) {
            while (resultSet.next()) {
                String catalog = trimToNull(resultSet.getString("TABLE_CATALOG"));
                String schemaName = trimToNull(resultSet.getString("TABLE_SCHEM"));
                if (schemaName != null) {
                    schemas.add(new SchemaMetadata(catalog, schemaName));
                }
            }
        }
        if (schemas.isEmpty()) {
            try (ResultSet catalogs = metaData.getCatalogs()) {
                while (catalogs.next()) {
                    String catalog = trimToNull(catalogs.getString(1));
                    if (catalog != null) {
                        schemas.add(new SchemaMetadata(catalog, catalog));
                    }
                }
            }
        }
        return schemas;
    }

    protected List<TableMetadata> loadTables(Connection connection, String schemaName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        List<TableMetadata> tables = new ArrayList<>();
        String schemaPattern = blankToNull(schemaName);
        try (ResultSet resultSet = metaData.getTables(catalogPattern(connection), schemaPattern, "%", new String[]{"TABLE", "VIEW"})) {
            while (resultSet.next()) {
                String schema = trimToNull(resultSet.getString("TABLE_SCHEM"));
                String tableName = trimToNull(resultSet.getString("TABLE_NAME"));
                String tableType = trimToNull(resultSet.getString("TABLE_TYPE"));
                String remarks = trimToNull(resultSet.getString("REMARKS"));
                if (tableName != null) {
                    tables.add(new TableMetadata(schema, tableName, tableType, remarks));
                }
            }
        }
        return tables;
    }

    protected List<ColumnMetadata> loadColumns(Connection connection, String schemaName, String tableName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        List<ColumnMetadata> columns = new ArrayList<>();
        String schemaPattern = blankToNull(schemaName);
        try (ResultSet resultSet = metaData.getColumns(catalogPattern(connection), schemaPattern, tableName, "%")) {
            while (resultSet.next()) {
                String schema = trimToNull(resultSet.getString("TABLE_SCHEM"));
                String table = trimToNull(resultSet.getString("TABLE_NAME"));
                String column = trimToNull(resultSet.getString("COLUMN_NAME"));
                String dataType = trimToNull(resultSet.getString("TYPE_NAME"));
                int size = resultSet.getInt("COLUMN_SIZE");
                boolean nullable = resultSet.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls;
                String remarks = trimToNull(resultSet.getString("REMARKS"));
                if (column != null) {
                    columns.add(new ColumnMetadata(schema, table, column, dataType, size, nullable, remarks));
                }
            }
        }
        return columns;
    }

    protected List<Map<String, Object>> previewRows(Connection connection, String schemaName, String tableName, int limit) throws SQLException {
        int safeLimit = Math.max(limit, 1);
        String sql = buildPreviewSql(connection, schemaName, tableName, safeLimit);
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement statement = connection.createStatement()) {
            statement.setMaxRows(safeLimit);
            try (ResultSet resultSet = statement.executeQuery(sql)) {
                ResultSetMetaData metaData = resultSet.getMetaData();
                int columnCount = metaData.getColumnCount();
                while (resultSet.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int index = 1; index <= columnCount; index++) {
                        row.put(metaData.getColumnLabel(index), materializePreviewValue(resultSet.getObject(index)));
                    }
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    protected QueryResult executeReadQuery(Connection connection,
                                           String sql,
                                           List<Object> parameters,
                                           QueryLimits limits) throws SQLException {
        long startedAt = System.nanoTime();
        QueryLimits safeLimits = limits.clampToProductLimits();
        int rowLimit = safeLimits.maxRows();
        long maxResultBytes = safeLimits.maxResultBytes();
        List<QueryColumn> columns = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        long resultBytes = 0L;
        boolean truncated = false;
        String truncationReason = "";

        connection.setReadOnly(true);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindQueryParameters(statement, parameters);
            statement.setMaxRows(rowLimit + 1);
            statement.setQueryTimeout(safeLimits.timeoutSeconds());
            try (ResultSet resultSet = statement.executeQuery()) {
                ResultSetMetaData metaData = resultSet.getMetaData();
                int columnCount = metaData.getColumnCount();
                List<String> labels = uniqueColumnLabels(metaData, columnCount);
                for (int index = 1; index <= columnCount; index++) {
                    columns.add(queryColumn(metaData, index, labels.get(index - 1)));
                }

                while (resultSet.next()) {
                    if (rows.size() >= rowLimit) {
                        truncated = true;
                        truncationReason = "ROW_LIMIT";
                        break;
                    }
                    Map<String, Object> row = new java.util.LinkedHashMap<>();
                    long rowBytes = 0L;
                    for (int index = 1; index <= columnCount; index++) {
                        Object value = materializeQueryValue(resultSet.getObject(index));
                        row.put(labels.get(index - 1), value);
                        rowBytes += estimateValueBytes(value);
                    }
                    if (resultBytes + rowBytes > maxResultBytes) {
                        truncated = true;
                        truncationReason = "RESULT_BYTES";
                        break;
                    }
                    rows.add(row);
                    resultBytes += rowBytes;
                }
            }
        }

        return new QueryResult(
                columns,
                rows,
                truncated,
                truncationReason,
                (System.nanoTime() - startedAt) / 1_000_000L,
                resultBytes
        );
    }

    private void bindQueryParameters(PreparedStatement statement, List<Object> parameters) throws SQLException {
        if (parameters == null || parameters.isEmpty()) {
            return;
        }
        for (int index = 0; index < parameters.size(); index++) {
            Object parameter = parameters.get(index);
            if (parameter != null
                    && !(parameter instanceof String)
                    && !(parameter instanceof Number)
                    && !(parameter instanceof Boolean)
                    && !(parameter instanceof byte[])) {
                throw new IllegalArgumentException("查询参数只支持字符串、数字、布尔值、二进制值或 null。");
            }
            statement.setObject(index + 1, parameter);
        }
    }

    private List<String> uniqueColumnLabels(ResultSetMetaData metaData, int columnCount) throws SQLException {
        List<String> labels = new ArrayList<>(columnCount);
        Map<String, Integer> occurrences = new java.util.LinkedHashMap<>();
        for (int index = 1; index <= columnCount; index++) {
            String label = trimToNull(metaData.getColumnLabel(index));
            if (label == null) {
                label = trimToNull(metaData.getColumnName(index));
            }
            if (label == null) {
                label = "column_" + index;
            }
            String key = label.toLowerCase(java.util.Locale.ROOT);
            int occurrence = occurrences.merge(key, 1, Integer::sum);
            labels.add(occurrence == 1 ? label : label + "#" + occurrence);
        }
        return labels;
    }

    private QueryColumn queryColumn(ResultSetMetaData metaData, int index, String label) {
        String dataType = safeMetadataValue(() -> metaData.getColumnTypeName(index));
        String sourceCatalog = safeMetadataValue(() -> metaData.getCatalogName(index));
        String sourceSchema = safeMetadataValue(() -> metaData.getSchemaName(index));
        String sourceTable = safeMetadataValue(() -> metaData.getTableName(index));
        String sourceColumn = safeMetadataValue(() -> metaData.getColumnName(index));
        boolean traceable = !sourceTable.isBlank() && !sourceColumn.isBlank();
        return new QueryColumn(
                label,
                dataType,
                sourceCatalog,
                sourceSchema,
                sourceTable,
                sourceColumn,
                traceable,
                false,
                null
        );
    }

    private Object materializeQueryValue(Object value) throws SQLException {
        return materializePreviewValue(value);
    }

    private long estimateValueBytes(Object value) {
        if (value == null) {
            return 4L;
        }
        if (value instanceof byte[] bytes) {
            return bytes.length;
        }
        return String.valueOf(value).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    private String safeMetadataValue(SqlMetadataReader reader) {
        try {
            String value = reader.read();
            return value == null ? "" : value.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    @FunctionalInterface
    private interface SqlMetadataReader {
        String read() throws Exception;
    }

    protected abstract String driverClassName();

    protected abstract String buildJdbcUrl(ConnectionDraft draft);

    protected String catalogPattern(Connection connection) throws SQLException {
        return connection.getCatalog();
    }

    protected Properties buildProperties(ConnectionDraft draft) {
        Properties properties = new Properties();
        if (draft.username() != null && !draft.username().isBlank()) {
            properties.setProperty("user", draft.username().trim());
        }
        if (draft.password() != null) {
            properties.setProperty("password", draft.password());
        }
        applyExtraOptions(properties, draft.extraOptions());
        return properties;
    }

    protected void ensureDriverLoaded() {
        try {
            Class.forName(driverClassName());
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("找不到 JDBC 驱动: " + driverClassName(), ex);
        }
    }

    protected Object materializePreviewValue(Object value) throws SQLException {
        if (value instanceof Clob clob) {
            return readClob(clob);
        }
        if (value instanceof Blob blob) {
            return readBlob(blob);
        }
        if (value instanceof SQLXML sqlxml) {
            try {
                return sqlxml.getString();
            } finally {
                freeQuietly(sqlxml);
            }
        }
        return value;
    }

    private String readClob(Clob clob) throws SQLException {
        try (Reader reader = clob.getCharacterStream()) {
            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[2048];
            int read;
            while ((read = reader.read(buffer)) >= 0) {
                builder.append(buffer, 0, read);
            }
            return builder.toString();
        } catch (IOException ex) {
            throw new SQLException("Failed to read CLOB preview value.", ex);
        } finally {
            freeQuietly(clob);
        }
    }

    private byte[] readBlob(Blob blob) throws SQLException {
        try (InputStream inputStream = blob.getBinaryStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, read);
            }
            return outputStream.toByteArray();
        } catch (IOException ex) {
            throw new SQLException("Failed to read BLOB preview value.", ex);
        } finally {
            freeQuietly(blob);
        }
    }

    private void freeQuietly(Clob clob) {
        try {
            clob.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    private void freeQuietly(Blob blob) {
        try {
            blob.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    private void freeQuietly(SQLXML sqlxml) {
        try {
            sqlxml.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    protected void applyExtraOptions(Properties properties, String extraOptions) {
        if (extraOptions == null || extraOptions.isBlank()) {
            return;
        }
        String[] pairs = extraOptions.split("[;\\n&]");
        for (String pair : pairs) {
            String entry = pair.trim();
            if (entry.isEmpty() || entry.startsWith("#")) {
                continue;
            }
            int index = entry.indexOf('=');
            if (index <= 0) {
                continue;
            }
            String key = entry.substring(0, index).trim();
            String value = entry.substring(index + 1).trim();
            if (!key.isEmpty()) {
                properties.setProperty(key, value);
            }
        }
    }

    protected String buildPreviewSql(Connection connection, String schemaName, String tableName, int limit) throws SQLException {
        int safeLimit = Math.max(limit, 1);
        String qualifiedTableName = qualifiedTableName(connection, schemaName, tableName);
        String orderByClause = buildPreviewOrderByClause(connection, schemaName, tableName);
        return switch (type()) {
            case SQL_SERVER -> "SELECT TOP " + safeLimit + " * FROM " + qualifiedTableName + orderByClause;
            case ORACLE -> "SELECT * FROM (SELECT * FROM " + qualifiedTableName + orderByClause + ") WHERE ROWNUM <= " + safeLimit;
            case DAMENG -> "SELECT * FROM " + qualifiedTableName + orderByClause + " FETCH FIRST " + safeLimit + " ROWS ONLY";
            default -> "SELECT * FROM " + qualifiedTableName + orderByClause + " LIMIT " + safeLimit;
        };
    }

    protected String qualifiedTableName(Connection connection, String schemaName, String tableName) throws SQLException {
        String quote = connection.getMetaData().getIdentifierQuoteString();
        if (schemaName == null || schemaName.isBlank()) {
            return quoteIdentifier(quote, tableName);
        }
        return quoteIdentifier(quote, schemaName) + "." + quoteIdentifier(quote, tableName);
    }

    protected String buildPreviewOrderByClause(Connection connection, String schemaName, String tableName) throws SQLException {
        List<String> orderColumns = previewOrderColumns(connection, schemaName, tableName);
        if (orderColumns.isEmpty()) {
            return "";
        }
        String quote = connection.getMetaData().getIdentifierQuoteString();
        return " ORDER BY " + orderColumns.stream()
                .map(columnName -> quoteIdentifier(quote, columnName))
                .collect(Collectors.joining(", "));
    }

    protected List<String> previewOrderColumns(Connection connection, String schemaName, String tableName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        List<PrimaryKeyColumn> primaryKeys = new ArrayList<>();
        try (ResultSet resultSet = metaData.getPrimaryKeys(catalogPattern(connection), blankToNull(schemaName), tableName)) {
            while (resultSet.next()) {
                String columnName = trimToNull(resultSet.getString("COLUMN_NAME"));
                if (columnName == null) {
                    continue;
                }
                primaryKeys.add(new PrimaryKeyColumn(resultSet.getShort("KEY_SEQ"), columnName));
            }
        }
        return primaryKeys.stream()
                .sorted(Comparator.comparingInt(PrimaryKeyColumn::keySeq))
                .map(PrimaryKeyColumn::columnName)
                .toList();
    }

    protected String quoteIdentifier(String quote, String identifier) {
        String safeIdentifier = identifier == null ? "" : identifier.trim();
        if (safeIdentifier.isEmpty()) {
            return safeIdentifier;
        }
        if (quote == null || quote.isBlank() || " ".equals(quote)) {
            return safeIdentifier;
        }
        return quote + safeIdentifier.replace(quote, quote + quote) + quote;
    }

    protected String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    protected String blankToNull(String value) {
        return trimToNull(value);
    }

    private ConnectionDraft scopedDraft(ConnectionDraft draft, String catalogName) {
        String normalizedCatalog = trimToNull(catalogName);
        if (normalizedCatalog == null || draft == null) {
            return draft;
        }
        if (normalizedCatalog.equalsIgnoreCase(trimToNull(draft.databaseName()))) {
            return draft;
        }
        return new ConnectionDraft(
                draft.id(),
                draft.name(),
                draft.dbType(),
                draft.host(),
                draft.port(),
                normalizedCatalog,
                draft.schemaName(),
                draft.username(),
                draft.password(),
                draft.extraOptions(),
                draft.active()
        );
    }

    @FunctionalInterface
    protected interface SqlWork<T> {
        T apply(Connection connection) throws Exception;
    }

    private record PrimaryKeyColumn(int keySeq, String columnName) {
    }
}
