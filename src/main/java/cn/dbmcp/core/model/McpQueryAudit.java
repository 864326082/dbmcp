package cn.dbmcp.core.model;

public record McpQueryAudit(Long id,
                            long profileId,
                            DbType dbType,
                            String statementType,
                            String statementHash,
                            boolean success,
                            Integer rowCount,
                            boolean truncated,
                            long durationMillis,
                            String errorMessage) {
}
