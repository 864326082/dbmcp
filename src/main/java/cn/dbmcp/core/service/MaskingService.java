package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.QueryColumn;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SensitiveMatch;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMaskOverview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MaskingService {
    public static final String UNTRACEABLE_QUERY_VALUE = "[已隐藏：无法确认来源]";

    private final MaskRuleResolver resolver = new MaskRuleResolver();
    private final SensitiveColumnMatcher sensitiveColumnMatcher = new SensitiveColumnMatcher();

    public PreviewData apply(List<ColumnMetadata> columns,
                             List<Map<String, Object>> rows,
                             List<MaskRule> rules,
                             String databaseName,
                             String schemaName,
                             String tableName) {
        return buildTableMaskOverview(columns, rows, rules, databaseName, schemaName, tableName, SensitiveColumnSettings.defaults(), false).previewData();
    }

    public PreviewData apply(List<ColumnMetadata> columns,
                             List<Map<String, Object>> rows,
                             List<MaskRule> rules,
                             String databaseName,
                             String schemaName,
                             String tableName,
                             SensitiveColumnSettings sensitiveColumnSettings,
                             boolean autoSensitiveMaskEnabled) {
        return buildTableMaskOverview(columns, rows, rules, databaseName, schemaName, tableName, sensitiveColumnSettings, autoSensitiveMaskEnabled).previewData();
    }

    public TableMaskOverview buildTableMaskOverview(List<ColumnMetadata> columns,
                                                    List<Map<String, Object>> rows,
                                                    List<MaskRule> rules,
                                                    String databaseName,
                                                    String schemaName,
                                                    String tableName,
                                                    SensitiveColumnSettings sensitiveColumnSettings,
                                                    boolean autoSensitiveMaskEnabled) {
        List<ColumnEvaluation> evaluations = new ArrayList<>();
        List<String> visibleColumns = new ArrayList<>();
        Map<String, MaskRule> effectiveRules = new LinkedHashMap<>();
        for (ColumnMetadata column : columns) {
            MaskRule manualRule = resolver.resolve(rules, databaseName, schemaName, tableName, column.columnName()).orElse(null);
            if (manualRule != null) {
                boolean visible = manualRule.visible() && manualRule.maskMode() != MaskMode.DENY;
                if (visible) {
                    visibleColumns.add(column.columnName());
                    effectiveRules.put(column.columnName(), manualRule);
                }
                evaluations.add(ColumnEvaluation.manual(column, manualRule, visible));
                continue;
            }

            if (autoSensitiveMaskEnabled) {
                SensitiveMatch sensitiveMatch = sensitiveColumnMatcher.findMatch(
                        databaseName,
                        schemaName,
                        tableName,
                        column.columnName(),
                        sensitiveColumnSettings
                ).orElse(null);
                if (sensitiveMatch != null) {
                    MaskRule autoRule = autoMaskRule(databaseName, schemaName, tableName, column.columnName(), sensitiveMatch.sensitiveType());
                    visibleColumns.add(column.columnName());
                    effectiveRules.put(column.columnName(), autoRule);
                    evaluations.add(ColumnEvaluation.auto(column, sensitiveMatch, autoRule));
                    continue;
                }
            }

            MaskRule defaultAllowRule = defaultAllowRule(databaseName, schemaName, tableName, column.columnName());
            visibleColumns.add(column.columnName());
            effectiveRules.put(column.columnName(), defaultAllowRule);
            evaluations.add(ColumnEvaluation.defaultAllow(column, defaultAllowRule));
        }

        List<Map<String, Object>> maskedRows = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> maskedRow = new LinkedHashMap<>();
            for (String columnName : visibleColumns) {
                MaskRule rule = effectiveRules.get(columnName);
                Object rawValue = previewValue(row, columnName);
                Object maskedValue = resolver.applyMask(rule, rawValue);
                maskedRow.put(columnName, normalizePreviewValue(maskedValue));
            }
            maskedRows.add(maskedRow);
        }

        Map<String, Object> firstRow = maskedRows.isEmpty() ? Map.of() : maskedRows.getFirst();
        List<TableMaskColumnState> states = new ArrayList<>(evaluations.size());
        for (ColumnEvaluation evaluation : evaluations) {
            Object previewValue = evaluation.visible() ? firstRow.get(evaluation.columnMetadata().columnName()) : null;
            states.add(new TableMaskColumnState(
                    evaluation.columnMetadata(),
                    evaluation.ruleOrigin(),
                    evaluation.maskMode(),
                    evaluation.replacement(),
                    evaluation.maskTemplate(),
                    evaluation.sensitiveType(),
                    evaluation.matchedKeyword(),
                    evaluation.matchedScopeRule(),
                    evaluation.manualRule(),
                    evaluation.effectiveRule(),
                    previewValue
            ));
        }

        PreviewData previewData = new PreviewData(visibleColumns, maskedRows, countAutoSensitive(states));
        return new TableMaskOverview(databaseName, schemaName, tableName, states, previewData);
    }

    /**
     * Applies the same masking precedence to an arbitrary JDBC result set.
     * Direct result columns use JDBC source provenance; derived columns are
     * hidden because their values cannot be safely associated with a source
     * column rule.
     */
    public QueryResult applyQueryMasking(QueryResult rawResult,
                                         List<MaskRule> rules,
                                         String defaultDatabaseName,
                                         SensitiveColumnSettings sensitiveColumnSettings,
                                         boolean autoSensitiveMaskEnabled) {
        return applyQueryMasking(
                rawResult,
                rules,
                defaultDatabaseName,
                null,
                sensitiveColumnSettings,
                autoSensitiveMaskEnabled
        );
    }

    public QueryResult applyQueryMasking(QueryResult rawResult,
                                         List<MaskRule> rules,
                                         String defaultDatabaseName,
                                         String defaultSchemaName,
                                         SensitiveColumnSettings sensitiveColumnSettings,
                                         boolean autoSensitiveMaskEnabled) {
        if (rawResult == null || rawResult.columns().isEmpty()) {
            return rawResult == null ? new QueryResult(List.of(), List.of(), false, "", 0L, 0L) : rawResult;
        }

        List<MaskRule> safeRules = rules == null ? List.of() : rules;
        List<QueryColumn> outputColumns = new ArrayList<>();
        Map<String, MaskRule> effectiveRules = new LinkedHashMap<>();
        Map<String, String> hiddenReasons = new LinkedHashMap<>();

        for (QueryColumn column : rawResult.columns()) {
            if (!column.sourceTraceable()) {
                outputColumns.add(column.withMasking(true, "派生列或来源不可追溯"));
                hiddenReasons.put(column.label(), UNTRACEABLE_QUERY_VALUE);
                continue;
            }

            String databaseName = firstNonBlank(column.sourceCatalog(), defaultDatabaseName);
            String schemaName = firstNonBlank(column.sourceSchema(), defaultSchemaName);
            String tableName = column.sourceTable();
            String sourceColumnName = column.sourceColumn();
            MaskRule manualRule = resolver.resolve(safeRules, databaseName, schemaName, tableName, sourceColumnName).orElse(null);
            if (manualRule != null) {
                boolean visible = manualRule.visible() && manualRule.maskMode() != MaskMode.DENY;
                if (!visible) {
                    continue;
                }
                effectiveRules.put(column.label(), manualRule);
                outputColumns.add(column.withMasking(manualRule.maskMode() != MaskMode.ALLOW, "手工规则"));
                continue;
            }

            if (autoSensitiveMaskEnabled) {
                SensitiveMatch sensitiveMatch = sensitiveColumnMatcher.findMatch(
                        databaseName,
                        schemaName,
                        tableName,
                        sourceColumnName,
                        sensitiveColumnSettings
                ).orElse(null);
                if (sensitiveMatch != null) {
                    MaskRule autoRule = autoMaskRule(
                            databaseName,
                            schemaName,
                            tableName,
                            sourceColumnName,
                            sensitiveMatch.sensitiveType()
                    );
                    effectiveRules.put(column.label(), autoRule);
                    outputColumns.add(column.withMasking(true, "自动敏感列：" + safeText(sensitiveMatch.matchedKeyword())));
                    continue;
                }
            }

            outputColumns.add(column.withMasking(false, null));
        }

        List<Map<String, Object>> outputRows = new ArrayList<>();
        for (Map<String, Object> rawRow : rawResult.rows()) {
            Map<String, Object> outputRow = new LinkedHashMap<>();
            for (QueryColumn column : outputColumns) {
                Object rawValue = previewValue(rawRow, column.label());
                Object value;
                if (hiddenReasons.containsKey(column.label())) {
                    value = rawValue == null ? null : hiddenReasons.get(column.label());
                } else {
                    MaskRule rule = effectiveRules.get(column.label());
                    value = rule == null ? rawValue : resolver.applyMask(rule, rawValue);
                }
                outputRow.put(column.label(), normalizePreviewValue(value));
            }
            outputRows.add(outputRow);
        }

        return new QueryResult(
                outputColumns,
                outputRows,
                rawResult.truncated(),
                rawResult.truncationReason(),
                rawResult.durationMillis(),
                estimateResultBytes(outputRows)
        );
    }

    static Object previewValue(Map<String, Object> row, String columnName) {
        if (row == null || columnName == null) {
            return null;
        }
        if (row.containsKey(columnName)) {
            return row.get(columnName);
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String key = entry.getKey();
            if (key != null && key.equalsIgnoreCase(columnName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private Object normalizePreviewValue(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Character character) {
            return character.toString();
        }
        if (value instanceof Enum<?> enumValue) {
            return enumValue.toString();
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (value instanceof java.sql.Clob clob) {
            return readClob(clob);
        }
        if (value instanceof java.sql.Blob blob) {
            return encodeBlob(blob);
        }
        if (value instanceof java.sql.SQLXML sqlxml) {
            return readSqlXml(sqlxml);
        }
        if (value instanceof java.util.Date || value instanceof java.time.temporal.TemporalAccessor) {
            return value.toString();
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> normalized = new ArrayList<>();
            for (Object item : iterable) {
                normalized.add(normalizePreviewValue(item));
            }
            return normalized;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> normalized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                normalized.put(String.valueOf(entry.getKey()), normalizePreviewValue(entry.getValue()));
            }
            return normalized;
        }
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            List<Object> normalized = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                normalized.add(normalizePreviewValue(java.lang.reflect.Array.get(value, i)));
            }
            return normalized;
        }
        return value.toString();
    }

    private String readClob(java.sql.Clob clob) {
        try (Reader reader = clob.getCharacterStream()) {
            StringBuilder builder = new StringBuilder();
            char[] buffer = new char[2048];
            int read;
            while ((read = reader.read(buffer)) >= 0) {
                builder.append(buffer, 0, read);
            }
            return builder.toString();
        } catch (Exception ex) {
            return valueToStringSafely(clob);
        } finally {
            freeQuietly(clob);
        }
    }

    private String encodeBlob(java.sql.Blob blob) {
        try (InputStream inputStream = blob.getBinaryStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, read);
            }
            return Base64.getEncoder().encodeToString(outputStream.toByteArray());
        } catch (Exception ex) {
            return valueToStringSafely(blob);
        } finally {
            freeQuietly(blob);
        }
    }

    private String readSqlXml(java.sql.SQLXML sqlxml) {
        try {
            return sqlxml.getString();
        } catch (Exception ex) {
            return valueToStringSafely(sqlxml);
        } finally {
            freeQuietly(sqlxml);
        }
    }

    private String valueToStringSafely(Object value) {
        return value == null ? null : value.toString();
    }

    private void freeQuietly(java.sql.Clob clob) {
        try {
            clob.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    private void freeQuietly(java.sql.Blob blob) {
        try {
            blob.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    private void freeQuietly(java.sql.SQLXML sqlxml) {
        try {
            sqlxml.free();
        } catch (Exception ignored) {
            // Ignore driver-specific cleanup failures for preview values.
        }
    }

    private int countAutoSensitive(List<TableMaskColumnState> states) {
        int count = 0;
        for (TableMaskColumnState state : states) {
            if (state.ruleOrigin() == RuleOrigin.AUTO) {
                count++;
            }
        }
        return count;
    }

    private MaskRule autoMaskRule(String databaseName, String schemaName, String tableName, String columnName, SensitiveType sensitiveType) {
        return switch (sensitiveType) {
            case PASSWORD -> new MaskRule(
                    null,
                    -1L,
                    MaskScopeType.COLUMN,
                    databaseName,
                    schemaName,
                    tableName,
                    columnName,
                    true,
                    MaskMode.MASK_FIXED,
                    "******",
                    null,
                    "auto sensitive column"
            );
            default -> new MaskRule(
                    null,
                    -1L,
                    MaskScopeType.COLUMN,
                    databaseName,
                    schemaName,
                    tableName,
                    columnName,
                    true,
                    MaskMode.MASK_TEMPLATE,
                    null,
                    templateFor(sensitiveType),
                    "auto sensitive column"
            );
        };
    }

    private MaskRule defaultAllowRule(String databaseName, String schemaName, String tableName, String columnName) {
        return new MaskRule(
                null,
                -1L,
                MaskScopeType.COLUMN,
                databaseName,
                schemaName,
                tableName,
                columnName,
                true,
                MaskMode.ALLOW,
                null,
                null,
                "default allow"
        );
    }

    private String firstNonBlank(String primary, String fallback) {
        return primary != null && !primary.isBlank() ? primary : fallback;
    }

    private String safeText(String value) {
        return value == null || value.isBlank() ? "命中敏感规则" : value;
    }

    private long estimateResultBytes(List<Map<String, Object>> rows) {
        long total = 0L;
        for (Map<String, Object> row : rows) {
            for (Object value : row.values()) {
                if (value != null) {
                    total += value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                }
            }
        }
        return total;
    }

    private record ColumnEvaluation(ColumnMetadata columnMetadata,
                                    RuleOrigin ruleOrigin,
                                     MaskMode maskMode,
                                     String replacement,
                                     MaskTemplate maskTemplate,
                                     SensitiveType sensitiveType,
                                     String matchedKeyword,
                                     String matchedScopeRule,
                                     MaskRule manualRule,
                                     MaskRule effectiveRule,
                                     boolean visible) {
        private static ColumnEvaluation manual(ColumnMetadata columnMetadata, MaskRule manualRule, boolean visible) {
            return new ColumnEvaluation(
                    columnMetadata,
                    RuleOrigin.MANUAL,
                    manualRule.maskMode(),
                    manualRule.replacement(),
                    manualRule.maskTemplate(),
                    null,
                    null,
                    null,
                    manualRule,
                    manualRule,
                    visible
            );
        }

        private static ColumnEvaluation auto(ColumnMetadata columnMetadata, SensitiveMatch sensitiveMatch, MaskRule effectiveRule) {
            return new ColumnEvaluation(
                    columnMetadata,
                    RuleOrigin.AUTO,
                    effectiveRule.maskMode(),
                    effectiveRule.replacement(),
                    effectiveRule.maskTemplate(),
                    sensitiveMatch.sensitiveType(),
                    sensitiveMatch.matchedKeyword(),
                    sensitiveMatch.matchedScopeRule(),
                    null,
                    effectiveRule,
                    true
            );
        }

        private static ColumnEvaluation defaultAllow(ColumnMetadata columnMetadata, MaskRule effectiveRule) {
            return new ColumnEvaluation(
                    columnMetadata,
                    RuleOrigin.DEFAULT_ALLOW,
                    MaskMode.ALLOW,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    effectiveRule,
                    true
            );
        }
    }

    private MaskTemplate templateFor(SensitiveType sensitiveType) {
        return switch (sensitiveType) {
            case PHONE -> MaskTemplate.PHONE_CN;
            case EMAIL -> MaskTemplate.EMAIL_BASIC;
            case ID_CARD -> MaskTemplate.ID_CARD_CN;
            case QQ -> MaskTemplate.QQ_BASIC;
            case WECHAT -> MaskTemplate.WECHAT_BASIC;
            case ADDRESS -> MaskTemplate.ADDRESS_BASIC;
            case NAME -> MaskTemplate.NAME_EDGE;
            case ACCOUNT_ID -> MaskTemplate.ACCOUNT_EDGE;
            case PASSWORD -> throw new IllegalArgumentException("PASSWORD auto masking uses fixed replacement, not a template.");
        };
    }
}
