package cn.dbmcp.core.model;

public record WriteExecutionResult(boolean committed,
                                   int updateCount,
                                   long auditId,
                                   String message) {
}
