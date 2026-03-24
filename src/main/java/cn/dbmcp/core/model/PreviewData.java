package cn.dbmcp.core.model;

import java.util.List;
import java.util.Map;

public record PreviewData(List<String> columns, List<Map<String, Object>> rows, int autoSensitiveColumnCount) {
    public static PreviewData empty() {
        return new PreviewData(List.of(), List.of(), 0);
    }
}
