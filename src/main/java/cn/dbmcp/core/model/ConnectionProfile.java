package cn.dbmcp.core.model;

public record ConnectionProfile(Long id,
                                String name,
                                DbType dbType,
                                String host,
                                int port,
                                String databaseName,
                                String schemaName,
                                String username,
                                String passwordCipher,
                                String extraOptions,
                                boolean active) {
}
