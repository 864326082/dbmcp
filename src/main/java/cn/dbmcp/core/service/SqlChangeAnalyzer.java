package cn.dbmcp.core.service;

import cn.dbmcp.core.model.SqlChangeAnalysis;
import cn.dbmcp.core.model.SqlRiskLevel;
import cn.dbmcp.core.model.SqlStatementClass;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SqlChangeAnalyzer {
    private static final Set<String> DML_TYPES = Set.of("INSERT", "UPDATE", "DELETE", "MERGE");
    private static final Set<String> DDL_TYPES = Set.of("CREATE", "ALTER", "DROP", "TRUNCATE", "RENAME");
    private static final Set<String> BLOCKED_TYPES = Set.of(
            "SELECT",
            "WITH",
            "CALL",
            "EXEC",
            "BEGIN",
            "COMMIT",
            "ROLLBACK",
            "GRANT",
            "REVOKE",
            "USE",
            "SET"
    );
    private static final Set<String> BLOCKED_DDL_OBJECT_TYPES = Set.of(
            "DATABASE",
            "USER",
            "ROLE",
            "LOGIN",
            "TABLESPACE",
            "SCHEMA",
            "FUNCTION",
            "PROCEDURE",
            "TRIGGER",
            "EXTENSION",
            "PACKAGE",
            "TYPE",
            "DOMAIN",
            "SERVER",
            "PUBLICATION",
            "SUBSCRIPTION"
    );
    private static final Set<String> CREATE_ALLOWED_OBJECT_TYPES = Set.of("TABLE", "INDEX");
    private static final Set<String> ALTER_ALLOWED_OBJECT_TYPES = Set.of("TABLE");
    private static final Set<String> DROP_ALLOWED_OBJECT_TYPES = Set.of("TABLE", "VIEW", "INDEX");
    private static final Set<String> TRUNCATE_ALLOWED_OBJECT_TYPES = Set.of("TABLE");
    private static final Set<String> RENAME_ALLOWED_OBJECT_TYPES = Set.of("TABLE", "VIEW", "INDEX");
    private static final Set<String> DDL_QUALIFIERS = Set.of(
            "OR",
            "REPLACE",
            "IF",
            "NOT",
            "EXISTS",
            "TEMP",
            "TEMPORARY",
            "UNLOGGED",
            "GLOBAL",
            "LOCAL",
            "UNIQUE",
            "MATERIALIZED",
            "NONCLUSTERED",
            "CLUSTERED"
    );

    public SqlChangeAnalysis analyze(String sql) {
        String rawSql = trimToNull(sql);
        if (rawSql == null) {
            return blocked("", "", "SQL 不能为空。");
        }

        String executableSql = stripTrailingSemicolon(rawSql);
        if (executableSql.isBlank()) {
            return blocked("", "", "SQL 不能为空。");
        }

        LexedSql lexed = lex(executableSql);
        if (lexed.unterminatedLiteral()) {
            return blocked(executableSql, lexed.normalizedSql(), "SQL 字符串、标识符或注释未正确结束。");
        }
        if (lexed.hasInnerSemicolon()) {
            return blocked(executableSql, lexed.normalizedSql(), "只支持单条变更 SQL，不支持多语句脚本。");
        }
        if (lexed.tokens().isEmpty()) {
            return blocked(executableSql, lexed.normalizedSql(), "无法识别 SQL 语句。");
        }

        String statementType = lexed.tokens().getFirst();
        if (BLOCKED_TYPES.contains(statementType)) {
            return blocked(executableSql, lexed.normalizedSql(), "当前仅支持单条 DML / DDL 变更 SQL，不支持查询、事务控制或权限语句。");
        }
        if (DML_TYPES.contains(statementType)) {
            return analyzeDml(executableSql, lexed, statementType);
        }
        if (DDL_TYPES.contains(statementType)) {
            return analyzeDdl(executableSql, lexed, statementType);
        }
        return blocked(executableSql, lexed.normalizedSql(), "当前仅支持 INSERT / UPDATE / DELETE / MERGE 与保守白名单内的 CREATE / ALTER / DROP / TRUNCATE / RENAME。");
    }

    private SqlChangeAnalysis analyzeDml(String executableSql, LexedSql lexed, String statementType) {
        SqlRiskLevel riskLevel = switch (statementType) {
            case "INSERT" -> SqlRiskLevel.LOW;
            case "UPDATE", "DELETE" -> SqlRiskLevel.MEDIUM;
            case "MERGE" -> SqlRiskLevel.HIGH;
            default -> SqlRiskLevel.MEDIUM;
        };
        String message = "已识别为 " + statementType + " DML。若桌面端已同时开启全局和当前连接写入，可直接执行。";
        return new SqlChangeAnalysis(
                true,
                executableSql,
                lexed.normalizedSql(),
                hashOf(lexed.normalizedSql()),
                SqlStatementClass.DML,
                statementType,
                false,
                false,
                riskLevel,
                message
        );
    }

    private SqlChangeAnalysis analyzeDdl(String executableSql, LexedSql lexed, String statementType) {
        String objectType = resolveDdlObjectType(lexed.tokens(), statementType);
        if (objectType == null) {
            return blocked(executableSql, lexed.normalizedSql(), "无法可靠识别 DDL 目标对象类型，已拒绝执行。");
        }
        if (BLOCKED_DDL_OBJECT_TYPES.contains(objectType)) {
            return blocked(executableSql, lexed.normalizedSql(), "当前不支持数据库级、账号级、可编程对象或高破坏性的 DDL。");
        }
        if (!isAllowedDdlObjectType(statementType, objectType)) {
            return blocked(executableSql, lexed.normalizedSql(), "当前仅支持保守白名单内的表级 DDL，对象类型 " + objectType + " 暂不允许通过 MCP 执行。");
        }
        if ("CREATE".equals(statementType) && containsQueryBackedCreate(lexed.tokens())) {
            return blocked(executableSql, lexed.normalizedSql(), "当前不支持带查询体的 CREATE DDL，例如 CREATE VIEW ... AS SELECT 或 CREATE TABLE ... AS SELECT。");
        }

        boolean destructive;
        SqlRiskLevel riskLevel;
        String message;
        switch (statementType) {
            case "CREATE" -> {
                destructive = false;
                riskLevel = SqlRiskLevel.MEDIUM;
                message = "已识别为 CREATE DDL。执行前请先向用户说明影响，并在确认后传入 confirmed=true。";
            }
            case "DROP", "TRUNCATE" -> {
                destructive = true;
                riskLevel = SqlRiskLevel.HIGH;
                message = "已识别为高风险 DDL（" + statementType + "）。执行前必须先向用户说明影响，并在确认后传入 confirmed=true。";
            }
            case "RENAME" -> {
                destructive = false;
                riskLevel = SqlRiskLevel.MEDIUM;
                message = "已识别为 RENAME DDL。执行前请先向用户说明影响，并在确认后传入 confirmed=true。";
            }
            case "ALTER" -> {
                AlterClassification classification = classifyAlter(lexed.tokens());
                if (classification == AlterClassification.UNSUPPORTED) {
                    return blocked(executableSql, lexed.normalizedSql(), "当前仅支持可明确分类的 ALTER TABLE ... ADD 或 ALTER TABLE ... DROP 语句。");
                }
                destructive = classification == AlterClassification.DROP;
                riskLevel = destructive ? SqlRiskLevel.HIGH : SqlRiskLevel.MEDIUM;
                message = destructive
                        ? "已识别为高风险 ALTER DDL（含 DROP 子句）。执行前必须先向用户说明影响，并在确认后传入 confirmed=true。"
                        : "已识别为 ALTER DDL（ADD 子句）。执行前请先向用户说明影响，并在确认后传入 confirmed=true。";
            }
            default -> throw new IllegalStateException("Unsupported DDL type: " + statementType);
        }

        return new SqlChangeAnalysis(
                true,
                executableSql,
                lexed.normalizedSql(),
                hashOf(lexed.normalizedSql()),
                SqlStatementClass.DDL,
                statementType,
                destructive,
                true,
                riskLevel,
                message
        );
    }

    private boolean isAllowedDdlObjectType(String statementType, String objectType) {
        return switch (statementType) {
            case "CREATE" -> CREATE_ALLOWED_OBJECT_TYPES.contains(objectType);
            case "ALTER" -> ALTER_ALLOWED_OBJECT_TYPES.contains(objectType);
            case "DROP" -> DROP_ALLOWED_OBJECT_TYPES.contains(objectType);
            case "TRUNCATE" -> TRUNCATE_ALLOWED_OBJECT_TYPES.contains(objectType);
            case "RENAME" -> RENAME_ALLOWED_OBJECT_TYPES.contains(objectType);
            default -> false;
        };
    }

    private boolean containsQueryBackedCreate(List<String> tokens) {
        for (int index = 0; index < tokens.size() - 1; index++) {
            if (!"AS".equals(tokens.get(index))) {
                continue;
            }
            String next = tokens.get(index + 1);
            if ("SELECT".equals(next) || "TABLE".equals(next) || "WITH".equals(next)) {
                return true;
            }
        }
        return false;
    }

    private SqlChangeAnalysis blocked(String executableSql, String normalizedSql, String message) {
        String safeExecutableSql = executableSql == null ? "" : executableSql;
        String safeNormalizedSql = normalizedSql == null ? "" : normalizedSql;
        return new SqlChangeAnalysis(
                false,
                safeExecutableSql,
                safeNormalizedSql,
                safeNormalizedSql.isBlank() ? "" : hashOf(safeNormalizedSql),
                null,
                null,
                false,
                false,
                SqlRiskLevel.BLOCKED,
                message
        );
    }

    private String resolveDdlObjectType(List<String> tokens, String statementType) {
        int index = 1;
        while (index < tokens.size()) {
            String token = tokens.get(index);
            if ("OR".equals(token) && index + 1 < tokens.size() && "REPLACE".equals(tokens.get(index + 1))) {
                index += 2;
                continue;
            }
            if (DDL_QUALIFIERS.contains(token)) {
                index++;
                continue;
            }
            if ("TRUNCATE".equals(statementType) && "TABLE".equals(token) && index + 1 < tokens.size()) {
                return token;
            }
            return token;
        }
        return null;
    }

    private AlterClassification classifyAlter(List<String> tokens) {
        boolean hasAdd = false;
        boolean hasDrop = false;
        for (int index = 2; index < tokens.size(); index++) {
            String token = tokens.get(index);
            if ("ADD".equals(token)) {
                hasAdd = true;
            } else if ("DROP".equals(token)) {
                hasDrop = true;
            }
        }
        if (hasAdd && !hasDrop) {
            return AlterClassification.ADD;
        }
        if (hasDrop && !hasAdd) {
            return AlterClassification.DROP;
        }
        return AlterClassification.UNSUPPORTED;
    }

    private LexedSql lex(String sql) {
        List<String> tokens = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        StringBuilder quotedIdentifier = new StringBuilder();
        State state = State.NORMAL;
        boolean hasInnerSemicolon = false;
        boolean unterminatedLiteral = false;

        for (int index = 0; index < sql.length(); index++) {
            char current = sql.charAt(index);
            char next = index + 1 < sql.length() ? sql.charAt(index + 1) : '\0';
            switch (state) {
                case NORMAL -> {
                    if (current == '\'') {
                        flushToken(tokens, token);
                        state = State.SINGLE_QUOTE;
                    } else if (current == '"') {
                        flushToken(tokens, token);
                        quotedIdentifier.setLength(0);
                        state = State.DOUBLE_QUOTED_IDENTIFIER;
                    } else if (current == '`') {
                        flushToken(tokens, token);
                        quotedIdentifier.setLength(0);
                        state = State.BACKTICK_IDENTIFIER;
                    } else if (current == '[') {
                        flushToken(tokens, token);
                        quotedIdentifier.setLength(0);
                        state = State.BRACKET_IDENTIFIER;
                    } else if (current == '-' && next == '-') {
                        flushToken(tokens, token);
                        state = State.LINE_COMMENT;
                        index++;
                    } else if (current == '/' && next == '*') {
                        flushToken(tokens, token);
                        state = State.BLOCK_COMMENT;
                        index++;
                    } else if (current == ';') {
                        flushToken(tokens, token);
                        hasInnerSemicolon = true;
                    } else if (Character.isLetterOrDigit(current) || current == '_' || current == '$') {
                        token.append(Character.toUpperCase(current));
                    } else {
                        flushToken(tokens, token);
                    }
                }
                case SINGLE_QUOTE -> {
                    if (current == '\'' && next == '\'') {
                        index++;
                    } else if (current == '\'') {
                        state = State.NORMAL;
                    }
                }
                case DOUBLE_QUOTED_IDENTIFIER -> {
                    if (current == '"' && next == '"') {
                        quotedIdentifier.append('"');
                        index++;
                    } else if (current == '"') {
                        flushQuotedIdentifier(tokens, quotedIdentifier);
                        state = State.NORMAL;
                    } else {
                        quotedIdentifier.append(current);
                    }
                }
                case BACKTICK_IDENTIFIER -> {
                    if (current == '`' && next == '`') {
                        quotedIdentifier.append('`');
                        index++;
                    } else if (current == '`') {
                        flushQuotedIdentifier(tokens, quotedIdentifier);
                        state = State.NORMAL;
                    } else {
                        quotedIdentifier.append(current);
                    }
                }
                case BRACKET_IDENTIFIER -> {
                    if (current == ']' && next == ']') {
                        quotedIdentifier.append(']');
                        index++;
                    } else if (current == ']') {
                        flushQuotedIdentifier(tokens, quotedIdentifier);
                        state = State.NORMAL;
                    } else {
                        quotedIdentifier.append(current);
                    }
                }
                case LINE_COMMENT -> {
                    if (current == '\n' || current == '\r') {
                        state = State.NORMAL;
                    }
                }
                case BLOCK_COMMENT -> {
                    if (current == '*' && next == '/') {
                        state = State.NORMAL;
                        index++;
                    }
                }
            }
        }
        flushToken(tokens, token);
        if (state == State.SINGLE_QUOTE
                || state == State.DOUBLE_QUOTED_IDENTIFIER
                || state == State.BACKTICK_IDENTIFIER
                || state == State.BRACKET_IDENTIFIER
                || state == State.BLOCK_COMMENT) {
            unterminatedLiteral = true;
        }
        String normalizedSql = String.join(" ", tokens);
        return new LexedSql(tokens, normalizedSql, hasInnerSemicolon, unterminatedLiteral);
    }

    private void flushToken(List<String> tokens, StringBuilder token) {
        if (token.isEmpty()) {
            return;
        }
        String value = token.toString();
        tokens.add(value.chars().allMatch(Character::isDigit) ? "#" : value);
        token.setLength(0);
    }

    private void flushQuotedIdentifier(List<String> tokens, StringBuilder quotedIdentifier) {
        String normalized = trimToNull(quotedIdentifier.toString());
        if (normalized != null) {
            tokens.add(normalized.toUpperCase(Locale.ROOT));
        }
        quotedIdentifier.setLength(0);
    }

    private String stripTrailingSemicolon(String sql) {
        int end = sql.length();
        while (end > 0 && Character.isWhitespace(sql.charAt(end - 1))) {
            end--;
        }
        if (end > 0 && sql.charAt(end - 1) == ';') {
            end--;
        }
        return sql.substring(0, end).trim();
    }

    private String hashOf(String normalizedSql) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(normalizedSql.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成 SQL 摘要。", ex);
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private enum State {
        NORMAL,
        SINGLE_QUOTE,
        DOUBLE_QUOTED_IDENTIFIER,
        BACKTICK_IDENTIFIER,
        BRACKET_IDENTIFIER,
        LINE_COMMENT,
        BLOCK_COMMENT
    }

    private enum AlterClassification {
        ADD,
        DROP,
        UNSUPPORTED
    }

    private record LexedSql(List<String> tokens,
                            String normalizedSql,
                            boolean hasInnerSemicolon,
                            boolean unterminatedLiteral) {
    }
}
