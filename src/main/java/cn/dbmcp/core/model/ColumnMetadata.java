package cn.dbmcp.core.model;

public record ColumnMetadata(String schemaName,
                             String tableName,
                             String columnName,
                             String dataType,
                             int columnSize,
                             boolean nullable,
                             String remarks) {
}
