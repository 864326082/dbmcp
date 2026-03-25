package cn.dbmcp.core.service;

import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.McpWriteAudit;
import cn.dbmcp.core.model.SqlChangeAnalysis;
import cn.dbmcp.core.model.SqlStatementClass;
import cn.dbmcp.core.model.WriteExecutionResult;
import cn.dbmcp.core.store.ProfileRepository;

import java.sql.SQLException;
import java.util.Objects;

public final class WriteService {
    static final long MISSING_AUDIT_ID = -1L;

    private final ProfileRepository repository;
    private final ConnectionService connectionService;
    private final SqlChangeAnalyzer analyzer;

    public WriteService(ProfileRepository repository, ConnectionService connectionService) {
        this(repository, connectionService, new SqlChangeAnalyzer());
    }

    WriteService(ProfileRepository repository, ConnectionService connectionService, SqlChangeAnalyzer analyzer) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.connectionService = Objects.requireNonNull(connectionService, "connectionService");
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer");
    }

    public SqlChangeAnalysis analyze(String sql) {
        return analyzer.analyze(sql);
    }

    public WriteExecutionResult execute(ConnectionDraft draft, SqlChangeAnalysis analysis, boolean confirmedByClient) throws Exception {
        ConnectionDraft normalizedDraft = connectionService.normalizeDraft(draft);
        if (normalizedDraft == null || normalizedDraft.id() == null) {
            throw new IllegalArgumentException("仅支持已保存连接的变更 SQL 执行。");
        }
        if (!normalizedDraft.dbType().isRelational()) {
            throw new IllegalArgumentException("当前连接类型暂不支持 MCP 写入。");
        }
        if (analysis == null || !analysis.supported()) {
            throw new IllegalArgumentException(analysis == null ? "无法识别 SQL 语句。" : analysis.message());
        }
        if (analysis.isDdl() && !confirmedByClient) {
            throw new IllegalArgumentException("DDL 执行前必须先调用 validate_change_sql，向用户说明影响并在确认后传入 confirmed=true。");
        }

        DatabaseAdapter adapter = connectionService.adapterFor(normalizedDraft.dbType());
        if (!adapter.supportsWriteSql()) {
            throw new IllegalArgumentException("当前数据库类型暂不支持 MCP 写入。");
        }

        final int updateCount;
        try {
            updateCount = adapter.executeWriteSql(normalizedDraft, analysis.executableSql());
        } catch (Exception error) {
            String publicMessage = sanitizeExecutionFailure(error);
            recordFailure(normalizedDraft, analysis, confirmedByClient, publicMessage, error);
            throw new IllegalStateException(publicMessage, error);
        }

        long auditId = saveSuccessAudit(normalizedDraft, analysis, confirmedByClient, updateCount);
        return new WriteExecutionResult(
                true,
                updateCount,
                auditId,
                buildSuccessMessage(analysis, updateCount, auditId != MISSING_AUDIT_ID)
        );
    }

    private long saveSuccessAudit(ConnectionDraft draft,
                                  SqlChangeAnalysis analysis,
                                  boolean confirmedByClient,
                                  int updateCount) {
        try {
            return repository.saveMcpWriteAudit(new McpWriteAudit(
                    null,
                    draft.id(),
                    draft.dbType(),
                    analysis.statementClass(),
                    analysis.statementType(),
                    analysis.destructive(),
                    confirmedByClient,
                    analysis.statementHash(),
                    true,
                    updateCount,
                    null
            ));
        } catch (Exception ignored) {
            return MISSING_AUDIT_ID;
        }
    }

    private String buildSuccessMessage(SqlChangeAnalysis analysis, int updateCount, boolean auditRecorded) {
        String baseMessage = analysis.statementClass() == SqlStatementClass.DDL
                ? "执行成功。DDL 的最终提交语义以数据库实现为准。"
                : "执行成功，影响行数：" + updateCount + "。";
        if (auditRecorded) {
            return baseMessage;
        }
        return baseMessage + " 但本地写入审计保存失败，请勿将此视为变更 SQL 执行失败并自动重试。";
    }

    private void recordFailure(ConnectionDraft draft,
                               SqlChangeAnalysis analysis,
                               boolean confirmedByClient,
                               String publicMessage,
                               Exception original) {
        try {
            repository.saveMcpWriteAudit(new McpWriteAudit(
                    null,
                    draft.id(),
                    draft.dbType(),
                    analysis.statementClass(),
                    analysis.statementType(),
                    analysis.destructive(),
                    confirmedByClient,
                    analysis.statementHash(),
                    false,
                    null,
                    publicMessage
            ));
        } catch (Exception auditError) {
            original.addSuppressed(auditError);
        }
    }

    String sanitizeExecutionFailure(Throwable error) {
        SQLException sqlException = findSqlException(error);
        if (sqlException != null) {
            return buildSqlExceptionMessage(sqlException);
        }
        String simpleName = error == null ? null : error.getClass().getSimpleName();
        if (simpleName == null || simpleName.isBlank()) {
            simpleName = "Exception";
        }
        return "变更 SQL 执行失败（" + simpleName + "）。";
    }

    private SQLException findSqlException(Throwable error) {
        Throwable cursor = error;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlException) {
                return sqlException;
            }
            cursor = cursor.getCause();
        }
        return null;
    }

    private String buildSqlExceptionMessage(SQLException sqlException) {
        StringBuilder builder = new StringBuilder("数据库执行失败");
        String sqlState = blankToNull(sqlException.getSQLState());
        if (sqlState != null) {
            builder.append("（SQLState=").append(sqlState).append("）");
        }
        int errorCode = sqlException.getErrorCode();
        if (errorCode != 0) {
            builder.append("（Code=").append(errorCode).append("）");
        }
        builder.append("。");
        return builder.toString();
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
