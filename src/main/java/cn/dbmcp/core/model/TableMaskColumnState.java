package cn.dbmcp.core.model;

import java.util.Objects;

public record TableMaskColumnState(ColumnMetadata columnMetadata,
                                   RuleOrigin ruleOrigin,
                                   MaskMode maskMode,
                                   String replacement,
                                   MaskTemplate maskTemplate,
                                   SensitiveType sensitiveType,
                                   String matchedKeyword,
                                   String matchedScopeRule,
                                   MaskRule manualRule,
                                   MaskRule effectiveRule,
                                   Object previewValue) {
    public TableMaskColumnState {
        Objects.requireNonNull(columnMetadata, "columnMetadata");
        Objects.requireNonNull(ruleOrigin, "ruleOrigin");
        Objects.requireNonNull(maskMode, "maskMode");
    }

    public ColumnMetadata column() {
        return columnMetadata;
    }

    public boolean autoMatched() {
        return ruleOrigin == RuleOrigin.AUTO;
    }

    public Object sampleMaskedValue() {
        return previewValue;
    }
}
