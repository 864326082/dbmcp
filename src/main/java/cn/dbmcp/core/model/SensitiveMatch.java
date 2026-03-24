package cn.dbmcp.core.model;

import java.util.Objects;

public record SensitiveMatch(SensitiveType sensitiveType, String matchedKeyword, String matchedScopeRule) {
    public SensitiveMatch {
        Objects.requireNonNull(sensitiveType, "sensitiveType");
        Objects.requireNonNull(matchedKeyword, "matchedKeyword");
        if (matchedKeyword.isBlank()) {
            throw new IllegalArgumentException("matchedKeyword must not be blank");
        }
        if (matchedScopeRule != null && matchedScopeRule.isBlank()) {
            throw new IllegalArgumentException("matchedScopeRule must not be blank when present");
        }
    }
}
