package cn.dbmcp.core.model;

public record SqlChangeAnalysis(boolean supported,
                                String executableSql,
                                String normalizedSql,
                                String statementHash,
                                SqlStatementClass statementClass,
                                String statementType,
                                boolean destructive,
                                boolean requiresConfirmation,
                                SqlRiskLevel riskLevel,
                                String message) {
    public boolean isDdl() {
        return statementClass == SqlStatementClass.DDL;
    }
}
