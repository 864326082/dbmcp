package cn.dbmcp.core.service;

import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class MaskRuleResolver {
    private final MaskTemplateEngine maskTemplateEngine = new MaskTemplateEngine();

    public Optional<MaskRule> resolve(List<MaskRule> rules,
                                      String databaseName,
                                      String schemaName,
                                      String tableName,
                                      String columnName) {
        return rules.stream()
                .filter(rule -> matches(rule, databaseName, schemaName, tableName, columnName))
                .max(Comparator.comparingInt(this::score).thenComparingLong(rule -> rule.id() == null ? 0L : rule.id()));
    }

    public Object applyMask(MaskRule rule, Object rawValue) {
        if (rawValue == null || rule == null || !rule.visible() || rule.maskMode() == MaskMode.DENY) {
            return null;
        }
        return switch (rule.maskMode()) {
            case ALLOW -> rawValue;
            case MASK_ALL -> "******";
            case MASK_FIXED -> rule.replacement() == null || rule.replacement().isBlank() ? "******" : rule.replacement();
            case MASK_HASH -> Hashing.sha256(rawValue.toString());
            case MASK_TEMPLATE -> maskTemplateEngine.apply(rule.maskTemplate(), rawValue);
            case DENY -> null;
        };
    }

    private boolean matches(MaskRule rule,
                            String databaseName,
                            String schemaName,
                            String tableName,
                            String columnName) {
        if (!matchesValue(rule.databaseName(), databaseName)) {
            return false;
        }
        if (!matchesValue(rule.schemaName(), schemaName)) {
            return false;
        }
        if (!matchesValue(rule.tableName(), tableName)) {
            return false;
        }
        if (!matchesValue(rule.columnName(), columnName)) {
            return false;
        }
        return rule.scopeType() == inferScopeType(rule);
    }

    private MaskScopeType inferScopeType(MaskRule rule) {
        if (notBlank(rule.columnName())) {
            return MaskScopeType.COLUMN;
        }
        if (notBlank(rule.tableName())) {
            return MaskScopeType.TABLE;
        }
        if (notBlank(rule.schemaName())) {
            return MaskScopeType.SCHEMA;
        }
        return MaskScopeType.DATABASE;
    }

    private int score(MaskRule rule) {
        int score = 0;
        if (notBlank(rule.databaseName())) {
            score += 1;
        }
        if (notBlank(rule.schemaName())) {
            score += 2;
        }
        if (notBlank(rule.tableName())) {
            score += 4;
        }
        if (notBlank(rule.columnName())) {
            score += 8;
        }
        score += switch (inferScopeType(rule)) {
            case DATABASE -> 1;
            case SCHEMA -> 2;
            case TABLE -> 3;
            case COLUMN -> 4;
        };
        return score;
    }

    private boolean matchesValue(String ruleValue, String actualValue) {
        return !notBlank(ruleValue) || equalsIgnoreCase(ruleValue, actualValue);
    }

    private boolean equalsIgnoreCase(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static final class Hashing {
        private Hashing() {
        }

        private static String sha256(String value) {
            try {
                java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
                byte[] bytes = digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder builder = new StringBuilder();
                for (byte aByte : bytes) {
                    builder.append(String.format("%02x", aByte));
                }
                return builder.toString();
            } catch (Exception ex) {
                throw new IllegalStateException("哈希失败", ex);
            }
        }
    }
}
