package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.McpQueryAudit;
import cn.dbmcp.core.model.QueryLimits;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.SqlQueryAnalysis;
import cn.dbmcp.core.store.ProfileRepository;

import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class QueryService {
    private final ProfileRepository repository;
    private final ConnectionService connectionService;
    private final SqlQueryAnalyzer analyzer;
    private final MaskingService maskingService;

    public QueryService(ProfileRepository repository, ConnectionService connectionService) {
        this(repository, connectionService, new SqlQueryAnalyzer(), new MaskingService());
    }

    QueryService(ProfileRepository repository,
                 ConnectionService connectionService,
                 SqlQueryAnalyzer analyzer,
                 MaskingService maskingService) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.connectionService = Objects.requireNonNull(connectionService, "connectionService");
        this.analyzer = Objects.requireNonNull(analyzer, "analyzer");
        this.maskingService = Objects.requireNonNull(maskingService, "maskingService");
    }

    public SqlQueryAnalysis analyze(String sql) {
        return analyzer.analyze(sql);
    }

    public QueryResult execute(ConnectionDraft draft,
                               SqlQueryAnalysis analysis,
                               List<Object> parameters,
                               QueryLimits limits,
                               SensitiveColumnSettings sensitiveColumnSettings,
                               boolean autoSensitiveMaskEnabled) throws Exception {
        ConnectionDraft normalizedDraft = connectionService.normalizeDraft(draft);
        if (normalizedDraft == null || normalizedDraft.id() == null) {
            throw new IllegalArgumentException("仅支持已保存连接的只读 SQL 查询。");
        }
        if (!normalizedDraft.dbType().isRelational()) {
            throw new IllegalArgumentException("当前连接类型暂不支持只读 SQL 查询。");
        }
        if (analysis == null || !analysis.supported()) {
            throw new IllegalArgumentException(analysis == null ? "无法识别只读 SQL。" : analysis.message());
        }

        validateParameters(parameters);
        QueryLimits safeLimits = limits == null ? QueryLimits.defaults() : limits.clampToProductLimits();
        DatabaseAdapter adapter = connectionService.adapterFor(normalizedDraft.dbType());
        if (!adapter.supportsReadQuery()) {
            throw new IllegalArgumentException("当前数据库类型暂不支持只读 SQL 查询。");
        }

        long startedAt = System.nanoTime();
        try {
            QueryResult rawResult = adapter.executeReadQuery(
                    normalizedDraft,
                    analysis.executableSql(),
                    parameters == null ? List.of() : List.copyOf(parameters),
                    safeLimits
            );
            List<cn.dbmcp.core.model.MaskRule> rules = repository.findRules(normalizedDraft.id());
            boolean autoMask = autoSensitiveMaskEnabled;
            QueryResult maskedResult = maskingService.applyQueryMasking(
                    rawResult,
                    rules,
                    normalizedDraft.databaseName(),
                    normalizedDraft.schemaName(),
                    sensitiveColumnSettings == null ? SensitiveColumnSettings.defaults() : sensitiveColumnSettings,
                    autoMask
            );
            QueryResult boundedResult = enforceOutputLimits(maskedResult, safeLimits);
            saveSuccessAudit(normalizedDraft, analysis, boundedResult, elapsedMillis(startedAt));
            return boundedResult;
        } catch (Exception error) {
            String publicMessage = sanitizeExecutionFailure(error);
            recordFailure(normalizedDraft, analysis, publicMessage, elapsedMillis(startedAt));
            throw new IllegalStateException(publicMessage, error);
        }
    }

    private void validateParameters(List<Object> parameters) {
        if (parameters == null) {
            return;
        }
        for (Object parameter : parameters) {
            if (parameter != null
                    && !(parameter instanceof String)
                    && !(parameter instanceof Number)
                    && !(parameter instanceof Boolean)
                    && !(parameter instanceof byte[])) {
                throw new IllegalArgumentException("查询参数只支持字符串、数字、布尔值、二进制值或 null。");
            }
        }
    }

    private QueryResult enforceOutputLimits(QueryResult result, QueryLimits limits) {
        List<Map<String, Object>> boundedRows = new ArrayList<>();
        long resultBytes = 0L;
        boolean truncated = result.truncated();
        String truncationReason = result.truncationReason();
        for (Map<String, Object> row : result.rows()) {
            if (boundedRows.size() >= limits.maxRows()) {
                truncated = true;
                truncationReason = "ROW_LIMIT";
                break;
            }
            long rowBytes = estimateRowBytes(row);
            if (resultBytes + rowBytes > limits.maxResultBytes()) {
                truncated = true;
                truncationReason = "RESULT_BYTES";
                break;
            }
            boundedRows.add(new LinkedHashMap<>(row));
            resultBytes += rowBytes;
        }
        return new QueryResult(
                result.columns(),
                boundedRows,
                truncated,
                truncationReason,
                result.durationMillis(),
                resultBytes
        );
    }

    private long estimateRowBytes(Map<String, Object> row) {
        long total = 0L;
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            total += entry.getKey().getBytes(StandardCharsets.UTF_8).length;
            if (entry.getValue() != null) {
                total += entry.getValue().toString().getBytes(StandardCharsets.UTF_8).length;
            }
        }
        return total;
    }

    private void saveSuccessAudit(ConnectionDraft draft,
                                  SqlQueryAnalysis analysis,
                                  QueryResult result,
                                  long durationMillis) {
        try {
            repository.saveMcpQueryAudit(new McpQueryAudit(
                    null,
                    draft.id(),
                    draft.dbType(),
                    analysis.statementType(),
                    analysis.statementHash(),
                    true,
                    result.rows().size(),
                    result.truncated(),
                    durationMillis,
                    null
            ));
        } catch (Exception ignored) {
            // Query results remain usable when local audit persistence is unavailable.
        }
    }

    private void recordFailure(ConnectionDraft draft,
                               SqlQueryAnalysis analysis,
                               String publicMessage,
                               long durationMillis) {
        try {
            repository.saveMcpQueryAudit(new McpQueryAudit(
                    null,
                    draft.id(),
                    draft.dbType(),
                    analysis == null ? "" : analysis.statementType(),
                    analysis == null ? "" : analysis.statementHash(),
                    false,
                    null,
                    false,
                    durationMillis,
                    publicMessage
            ));
        } catch (Exception ignored) {
            // Query failure reporting must not expose the raw SQL or mask the original failure.
        }
    }

    String sanitizeExecutionFailure(Throwable error) {
        SQLException sqlException = findSqlException(error);
        if (sqlException != null) {
            StringBuilder builder = new StringBuilder("数据库查询失败");
            String sqlState = blankToNull(sqlException.getSQLState());
            if (sqlState != null) {
                builder.append("（SQLState=").append(sqlState).append("）");
            }
            int errorCode = sqlException.getErrorCode();
            if (errorCode != 0) {
                builder.append("（Code=").append(errorCode).append("）");
            }
            return builder.append("。").toString();
        }
        String simpleName = error == null ? null : error.getClass().getSimpleName();
        if (simpleName == null || simpleName.isBlank()) {
            simpleName = "Exception";
        }
        return "只读 SQL 查询失败（" + simpleName + "）。";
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

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000L;
    }

    private String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
