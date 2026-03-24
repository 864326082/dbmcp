package cn.dbmcp.core.model;

import java.util.List;
import java.util.Objects;

public record TableMaskOverview(String catalogName,
                                String schemaName,
                                String tableName,
                                List<TableMaskColumnState> columns,
                                PreviewData previewData) {
    public TableMaskOverview(String schemaName,
                             String tableName,
                             List<TableMaskColumnState> columns,
                             PreviewData previewData) {
        this(null, schemaName, tableName, columns, previewData);
    }

    public TableMaskOverview {
        Objects.requireNonNull(schemaName, "schemaName");
        Objects.requireNonNull(tableName, "tableName");
        Objects.requireNonNull(columns, "columns");
        Objects.requireNonNull(previewData, "previewData");
        columns = List.copyOf(columns);
    }
}
