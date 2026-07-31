package cn.dbmcp.core.model;

public record SqlQueryAnalysis(boolean supported,
                               String executableSql,
                               String normalizedSql,
                               String statementHash,
                               String statementType,
                               boolean readOnly,
                               SqlRiskLevel riskLevel,
                               String message) {
}
