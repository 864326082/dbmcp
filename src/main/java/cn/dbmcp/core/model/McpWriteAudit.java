package cn.dbmcp.core.model;

public record McpWriteAudit(Long id,
                            long profileId,
                            DbType dbType,
                            SqlStatementClass statementClass,
                            String statementType,
                            boolean destructive,
                            boolean confirmedByClient,
                            String statementHash,
                            boolean success,
                            Integer updateCount,
                            String errorMessage) {
}
