package cn.dbmcp.core.model;

public record ConnectionDraft(Long id,
                              String name,
                              DbType dbType,
                              String host,
                              int port,
                              String databaseName,
                              String schemaName,
                              String username,
                              String password,
                              String extraOptions,
                              boolean active) {
}
