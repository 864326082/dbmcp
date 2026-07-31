package cn.dbmcp.core.model;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collections;

public record QueryResult(List<QueryColumn> columns,
                          List<Map<String, Object>> rows,
                          boolean truncated,
                          String truncationReason,
                          long durationMillis,
                          long resultBytes) {
    public QueryResult {
        columns = columns == null ? List.of() : List.copyOf(columns);
        rows = rows == null ? List.of() : rows.stream()
                .map(row -> Collections.unmodifiableMap(new LinkedHashMap<>(row)))
                .toList();
        truncationReason = truncationReason == null ? "" : truncationReason;
    }
}
