package cn.dbmcp.core.model;

public record MaskRule(Long id,
                       long profileId,
                       MaskScopeType scopeType,
                       String databaseName,
                       String schemaName,
                       String tableName,
                       String columnName,
                       boolean visible,
                       MaskMode maskMode,
                       String replacement,
                       MaskTemplate maskTemplate,
                       String notes) {
}
