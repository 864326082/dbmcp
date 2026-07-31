package cn.dbmcp.core.model;

public record QueryColumn(String label,
                          String dataType,
                          String sourceCatalog,
                          String sourceSchema,
                          String sourceTable,
                          String sourceColumn,
                          boolean sourceTraceable,
                          boolean masked,
                          String maskReason) {
    public QueryColumn withMasking(boolean newMasked, String newMaskReason) {
        return new QueryColumn(
                label,
                dataType,
                sourceCatalog,
                sourceSchema,
                sourceTable,
                sourceColumn,
                sourceTraceable,
                newMasked,
                newMaskReason
        );
    }
}
