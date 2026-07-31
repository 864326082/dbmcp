package cn.dbmcp.core.service;

import cn.dbmcp.core.model.SqlQueryAnalysis;
import cn.dbmcp.core.model.SqlRiskLevel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Conservative lexical gate for MCP read queries.
 *
 * <p>This is intentionally fail-closed. It is not a SQL formatter or a
 * complete dialect parser; the database remains responsible for parsing a
 * statement after this gate has established that it is a single read query.</p>
 */
public final class SqlQueryAnalyzer {
    private static final int MAX_SQL_LENGTH = 64 * 1024;
    private static final Set<String> FORBIDDEN_TOKENS = Set.of(
            "INSERT", "UPDATE", "DELETE", "MERGE",
            "CREATE", "ALTER", "DROP", "TRUNCATE", "RENAME",
            "CALL", "EXEC", "EXECUTE", "DO", "BEGIN", "COMMIT", "ROLLBACK",
            "GRANT", "REVOKE", "SET", "USE", "SHOW", "DESCRIBE", "DESC",
            "PRAGMA", "ATTACH", "DETACH", "COPY", "LOAD", "VACUUM", "ANALYZE",
            "RETURNING", "INTO", "LOCK", "SHARE"
    );

    public SqlQueryAnalysis analyze(String sql) {
        String rawSql = trimToNull(sql);
        if (rawSql == null) {
            return blocked("", "SQL 不能为空。");
        }
        if (rawSql.length() > MAX_SQL_LENGTH) {
            return blocked("", "SQL 长度不能超过 64 KiB。");
        }

        String executableSql = stripTrailingSemicolon(rawSql);
        if (executableSql.isBlank()) {
            return blocked("", "SQL 不能为空。");
        }

        LexedSql lexed = lex(executableSql);
        if (lexed.unterminatedLiteral()) {
            return blocked(executableSql, "SQL 字符串、标识符或注释未正确结束。");
        }
        if (lexed.hasInnerSemicolon()) {
            return blocked(executableSql, "只支持单条只读 SQL，不支持多语句脚本。");
        }
        if (lexed.tokens().isEmpty()) {
            return blocked(executableSql, "无法识别 SQL 语句。");
        }

        LexedToken firstToken = lexed.tokens().getFirst();
        if (!firstToken.keyword() || (!"SELECT".equals(firstToken.value()) && !"WITH".equals(firstToken.value()))) {
            return blocked(executableSql, "当前仅支持 SELECT / WITH 只读查询。");
        }
        for (LexedToken token : lexed.tokens()) {
            if (token.keyword() && FORBIDDEN_TOKENS.contains(token.value())) {
                return blocked(executableSql, "查询包含不允许的写入、控制、锁定或元数据命令。");
            }
        }

        String normalizedSql = lexed.normalizedSql();
        return new SqlQueryAnalysis(
                true,
                executableSql,
                normalizedSql,
                hashOf(normalizedSql),
                firstToken.value(),
                true,
                SqlRiskLevel.LOW,
                "已识别为只读查询。结果会受行数、超时、结果大小和列级脱敏限制。"
        );
    }

    public int maxSqlLength() {
        return MAX_SQL_LENGTH;
    }

    private SqlQueryAnalysis blocked(String executableSql, String message) {
        String safeSql = executableSql == null ? "" : executableSql;
        String normalizedSql = safeSql.isBlank() ? "" : hashInput(safeSql);
        return new SqlQueryAnalysis(
                false,
                safeSql,
                normalizedSql,
                normalizedSql.isBlank() ? "" : hashOf(normalizedSql),
                "",
                false,
                SqlRiskLevel.BLOCKED,
                message
        );
    }

    private LexedSql lex(String sql) {
        List<LexedToken> tokens = new ArrayList<>();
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
        return new LexedSql(
                tokens,
                String.join(" ", tokens.stream().map(LexedToken::value).toList()),
                hasInnerSemicolon,
                unterminatedLiteral
        );
    }

    private void flushToken(List<LexedToken> tokens, StringBuilder token) {
        if (token.isEmpty()) {
            return;
        }
        String value = token.toString();
        tokens.add(new LexedToken(value.chars().allMatch(Character::isDigit) ? "#" : value, true));
        token.setLength(0);
    }

    private void flushQuotedIdentifier(List<LexedToken> tokens, StringBuilder quotedIdentifier) {
        String normalized = trimToNull(quotedIdentifier.toString());
        if (normalized != null) {
            tokens.add(new LexedToken(normalized.toUpperCase(Locale.ROOT), false));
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

    private String hashInput(String sql) {
        LexedSql lexed = lex(stripTrailingSemicolon(sql));
        return lexed.normalizedSql().isBlank() ? sql.trim() : lexed.normalizedSql();
    }

    private String hashOf(String normalizedSql) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(normalizedSql.getBytes(StandardCharsets.UTF_8)));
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

    private record LexedSql(List<LexedToken> tokens,
                            String normalizedSql,
                            boolean hasInnerSemicolon,
                            boolean unterminatedLiteral) {
    }

    private record LexedToken(String value, boolean keyword) {
    }
}
