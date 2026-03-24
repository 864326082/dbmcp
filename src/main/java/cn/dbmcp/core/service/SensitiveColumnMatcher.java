package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.config.SensitiveScopeRule;
import cn.dbmcp.core.model.SensitiveMatch;
import cn.dbmcp.core.model.SensitiveType;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class SensitiveColumnMatcher {
    private static final Set<String> NAME_SUFFIX_TOKENS = Set.of(
            "cn", "en", "zh", "chs", "cht", "zhcn", "enus"
    );
    private static final Set<String> PASSWORD_SUFFIX_TOKENS = Set.of(
            "cn", "en", "zh", "chs", "cht", "zhcn", "enus",
            "hash", "sha", "sha1", "sha256", "sha512", "md5", "enc", "encrypted", "cipher", "digest"
    );

    public boolean matches(String columnName, SensitiveColumnSettings settings) {
        return findMatch(null, null, null, columnName, settings).isPresent();
    }

    public Optional<SensitiveMatch> findMatch(String columnName, SensitiveColumnSettings settings) {
        return findMatch(null, null, null, columnName, settings);
    }

    public boolean matches(String databaseName,
                           String schemaName,
                           String tableName,
                           String columnName,
                           SensitiveColumnSettings settings) {
        return findMatch(databaseName, schemaName, tableName, columnName, settings).isPresent();
    }

    public Optional<SensitiveMatch> findMatch(String databaseName,
                                              String schemaName,
                                              String tableName,
                                              String columnName,
                                              SensitiveColumnSettings settings) {
        if (columnName == null || columnName.isBlank() || settings == null) {
            return Optional.empty();
        }

        String normalizedColumnName = normalize(columnName);
        if (normalizedColumnName.isEmpty()) {
            return Optional.empty();
        }

        String compactColumnName = compact(normalizedColumnName);
        List<String> columnTokens = tokenize(normalizedColumnName);
        for (SensitiveType sensitiveType : SensitiveType.values()) {
            String matchedScopeRule = null;
            if (settings.isScopedOnly(sensitiveType)) {
                SensitiveScopeRule rule = settings.scopeRules(sensitiveType).stream()
                        .filter(candidate -> candidate.matches(databaseName, schemaName, tableName, columnName))
                        .findFirst()
                        .orElse(null);
                if (rule == null) {
                    continue;
                }
                matchedScopeRule = rule.toExpression();
            }
            for (String keyword : settings.keywords(sensitiveType)) {
                if (matchesKeyword(sensitiveType, compactColumnName, columnTokens, keyword)) {
                    return Optional.of(new SensitiveMatch(sensitiveType, keyword.trim(), matchedScopeRule));
                }
            }
        }
        return Optional.empty();
    }

    private boolean matchesKeyword(SensitiveType sensitiveType,
                                   String compactColumnName,
                                   List<String> columnTokens,
                                   String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return false;
        }

        String normalizedKeyword = compact(normalize(keyword));
        if (normalizedKeyword.isEmpty()) {
            return false;
        }

        if (isAsciiOnly(normalizedKeyword)) {
            if (usesStrictAsciiMatching(sensitiveType)) {
                List<String> keywordTokens = tokenize(keyword);
                if (keywordTokens.isEmpty()) {
                    return false;
                }
                if (keywordTokens.size() == 1) {
                    return matchesStrictSingleTokenKeyword(sensitiveType, compactColumnName, columnTokens, normalizedKeyword);
                }
                return compactColumnName.equals(normalizedKeyword)
                        || containsTokenSequence(columnTokens, keywordTokens);
            }
            if (normalizedKeyword.length() < 3) {
                return compactColumnName.equals(normalizedKeyword) || columnTokens.contains(normalizedKeyword);
            }
            return compactColumnName.contains(normalizedKeyword);
        }

        return compactColumnName.contains(normalizedKeyword);
    }

    private boolean containsTokenSequence(List<String> columnTokens, List<String> keywordTokens) {
        if (columnTokens.size() < keywordTokens.size()) {
            return false;
        }
        for (int start = 0; start <= columnTokens.size() - keywordTokens.size(); start++) {
            boolean matches = true;
            for (int offset = 0; offset < keywordTokens.size(); offset++) {
                if (!keywordTokens.get(offset).equals(columnTokens.get(start + offset))) {
                    matches = false;
                    break;
                }
            }
            if (matches) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesStrictSingleTokenKeyword(SensitiveType sensitiveType,
                                                    String compactColumnName,
                                                    List<String> columnTokens,
                                                    String normalizedKeyword) {
        if (compactColumnName.equals(normalizedKeyword)) {
            return true;
        }
        for (int index = 0; index < columnTokens.size(); index++) {
            if (!normalizedKeyword.equals(columnTokens.get(index))) {
                continue;
            }
            if (index == columnTokens.size() - 1) {
                return true;
            }
            if (sensitiveType == SensitiveType.NAME && trailingTokensAllowed(columnTokens, index + 1, NAME_SUFFIX_TOKENS)) {
                return true;
            }
            if (sensitiveType == SensitiveType.PASSWORD && trailingTokensAllowed(columnTokens, index + 1, PASSWORD_SUFFIX_TOKENS)) {
                return true;
            }
        }
        return false;
    }

    private boolean trailingTokensAllowed(List<String> columnTokens, int startIndex, Set<String> allowedTokens) {
        if (startIndex >= columnTokens.size()) {
            return true;
        }
        for (int index = startIndex; index < columnTokens.size(); index++) {
            if (!allowedTokens.contains(columnTokens.get(index))) {
                return false;
            }
        }
        return true;
    }

    private boolean usesStrictAsciiMatching(SensitiveType sensitiveType) {
        return sensitiveType == SensitiveType.NAME
                || sensitiveType == SensitiveType.PASSWORD
                || sensitiveType == SensitiveType.ACCOUNT_ID;
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).trim();
    }

    private String compact(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isLetterOrDigit(current) || isCjk(current)) {
                builder.append(Character.toLowerCase(current));
            }
        }
        return builder.toString();
    }

    private List<String> tokenize(String value) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (isDelimiter(character)) {
                flushToken(tokens, current);
                continue;
            }

            if (current.length() > 0 && shouldSplitToken(current.charAt(current.length() - 1), character, i + 1 < value.length() ? value.charAt(i + 1) : 0)) {
                flushToken(tokens, current);
            }
            current.append(character);
        }
        flushToken(tokens, current);

        List<String> normalizedTokens = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            normalizedTokens.add(compact(token));
        }
        return normalizedTokens;
    }

    private void flushToken(List<String> tokens, StringBuilder current) {
        if (current.length() == 0) {
            return;
        }
        tokens.add(current.toString());
        current.setLength(0);
    }

    private boolean shouldSplitToken(char previous, char current, char next) {
        boolean previousAscii = isAsciiAlnum(previous);
        boolean currentAscii = isAsciiAlnum(current);
        boolean previousCjk = isCjk(previous);
        boolean currentCjk = isCjk(current);

        if ((previousAscii && currentCjk) || (previousCjk && currentAscii)) {
            return true;
        }
        if (isAsciiLower(previous) && isAsciiUpper(current)) {
            return true;
        }
        return isAsciiUpper(previous) && isAsciiUpper(current) && next != 0 && isAsciiLower(next);
    }

    private boolean isDelimiter(char value) {
        return !Character.isLetterOrDigit(value) && !isCjk(value);
    }

    private boolean isAsciiOnly(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    private boolean isAsciiAlnum(char value) {
        return value <= 0x7F && Character.isLetterOrDigit(value);
    }

    private boolean isAsciiLower(char value) {
        return value <= 0x7F && Character.isLowerCase(value);
    }

    private boolean isAsciiUpper(char value) {
        return value <= 0x7F && Character.isUpperCase(value);
    }

    private boolean isCjk(char value) {
        return Character.UnicodeScript.of(value) == Character.UnicodeScript.HAN;
    }
}
