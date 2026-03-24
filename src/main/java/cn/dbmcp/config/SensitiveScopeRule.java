package cn.dbmcp.config;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

public record SensitiveScopeRule(String databasePattern,
                                 String schemaPattern,
                                 String tablePattern,
                                 String columnPattern) {
    private static final Map<String, String> KEY_ORDER = Map.of(
            "database", "database",
            "schema", "schema",
            "table", "table",
            "column", "column"
    );

    public SensitiveScopeRule {
        databasePattern = trimToNull(databasePattern);
        schemaPattern = trimToNull(schemaPattern);
        tablePattern = trimToNull(tablePattern);
        columnPattern = trimToNull(columnPattern);
    }

    public boolean matches(String databaseName, String schemaName, String tableName, String columnName) {
        return wildcardMatches(databasePattern, databaseName)
                && wildcardMatches(schemaPattern, schemaName)
                && wildcardMatches(tablePattern, tableName)
                && wildcardMatches(columnPattern, columnName);
    }

    public String toExpression() {
        LinkedHashMap<String, String> segments = new LinkedHashMap<>();
        if (databasePattern != null) {
            segments.put("database", databasePattern);
        }
        if (schemaPattern != null) {
            segments.put("schema", schemaPattern);
        }
        if (tablePattern != null) {
            segments.put("table", tablePattern);
        }
        if (columnPattern != null) {
            segments.put("column", columnPattern);
        }
        if (segments.isEmpty()) {
            return "database=;schema=;table=;column=";
        }
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : segments.entrySet()) {
            if (builder.length() > 0) {
                builder.append(';');
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return builder.toString();
    }

    public static SensitiveScopeRule parse(String expression) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("Scope rule must not be blank.");
        }
        String[] rawSegments = expression.split(";");
        LinkedHashMap<String, String> values = new LinkedHashMap<>();
        for (String rawSegment : rawSegments) {
            String segment = rawSegment == null ? "" : rawSegment.trim();
            if (segment.isEmpty()) {
                continue;
            }
            int equalsIndex = segment.indexOf('=');
            if (equalsIndex < 0) {
                throw new IllegalArgumentException("Scope rule segment must use key=value syntax: " + segment);
            }
            String key = segment.substring(0, equalsIndex).trim().toLowerCase();
            String canonicalKey = KEY_ORDER.get(key);
            if (canonicalKey == null) {
                throw new IllegalArgumentException("Unsupported scope rule key: " + key);
            }
            if (values.containsKey(canonicalKey)) {
                throw new IllegalArgumentException("Duplicate scope rule key: " + canonicalKey);
            }
            values.put(canonicalKey, segment.substring(equalsIndex + 1).trim());
        }
        if (values.isEmpty()) {
            throw new IllegalArgumentException("Scope rule must contain at least one key=value segment.");
        }
        return new SensitiveScopeRule(
                values.get("database"),
                values.get("schema"),
                values.get("table"),
                values.get("column")
        );
    }

    private boolean wildcardMatches(String pattern, String value) {
        if (pattern == null || pattern.isBlank()) {
            return true;
        }
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalizedPattern = normalize(pattern);
        String normalizedValue = normalize(value);
        if (!normalizedPattern.contains("*")) {
            return normalizedPattern.equals(normalizedValue);
        }
        StringBuilder regex = new StringBuilder("^");
        for (int index = 0; index < normalizedPattern.length(); index++) {
            char current = normalizedPattern.charAt(index);
            if (current == '*') {
                regex.append(".*");
            } else {
                regex.append(Pattern.quote(String.valueOf(current)));
            }
        }
        regex.append('$');
        return Pattern.compile(regex.toString()).matcher(normalizedValue).matches();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalize(String value) {
        Objects.requireNonNull(value, "value");
        return Normalizer.normalize(value, Normalizer.Form.NFKC).trim().toLowerCase();
    }
}
