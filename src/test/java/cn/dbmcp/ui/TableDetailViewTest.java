package cn.dbmcp.ui;

import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMaskOverview;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableDetailViewTest {
    @BeforeAll
    static void startToolkit() throws Exception {
        JavaFxRobotTestSupport.ensureToolkitStarted();
    }

    @Test
    void previewTableReadsRowsCaseInsensitively() throws Exception {
        Stage stage = JavaFxRobotTestSupport.runOnFxThread(() -> {
            TableDetailView view = new TableDetailView(DbType.SQL_SERVER, state -> {
            }, () -> {
            });
            view.setOverview(sampleOverview());

            Stage currentStage = new Stage();
            currentStage.setScene(new Scene(new VBox(view.getRoot()), 960, 720));
            currentStage.show();
            return currentStage;
        });

        try {
            JavaFxRobotTestSupport.waitForFxEvents();
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                @SuppressWarnings("unchecked")
                TableView<Map<String, Object>> previewTable = (TableView<Map<String, Object>>) stage.getScene().lookup("#table-detail-preview-table");
                assertNotNull(previewTable);
                assertEquals(1, previewTable.getItems().size());

                Map<String, Object> firstRow = previewTable.getItems().getFirst();
                @SuppressWarnings("unchecked")
                TableColumn<Map<String, Object>, String> idColumn = (TableColumn<Map<String, Object>, String>) previewTable.getColumns().get(0);
                @SuppressWarnings("unchecked")
                TableColumn<Map<String, Object>, String> customerColumn = (TableColumn<Map<String, Object>, String>) previewTable.getColumns().get(1);
                @SuppressWarnings("unchecked")
                TableColumn<Map<String, Object>, String> phoneColumn = (TableColumn<Map<String, Object>, String>) previewTable.getColumns().get(2);

                assertEquals("1001", idColumn.getCellObservableValue(firstRow).getValue());
                assertEquals("Alice Zhang", customerColumn.getCellObservableValue(firstRow).getValue());
                assertEquals("138****8000", phoneColumn.getCellObservableValue(firstRow).getValue());
                return null;
            });
        } finally {
            JavaFxRobotTestSupport.closeWindow(stage);
        }
    }

    @Test
    void columnTableDisplaysMatchedScopeRuleWhenPresent() throws Exception {
        Stage stage = JavaFxRobotTestSupport.runOnFxThread(() -> {
            TableDetailView view = new TableDetailView(DbType.SQL_SERVER, state -> {
            }, () -> {
            });
            view.setOverview(scopeOverview());

            Stage currentStage = new Stage();
            currentStage.setScene(new Scene(new VBox(view.getRoot()), 960, 720));
            currentStage.show();
            return currentStage;
        });

        try {
            JavaFxRobotTestSupport.waitForFxEvents();
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                @SuppressWarnings("unchecked")
                TableView<TableMaskColumnState> columnTable = (TableView<TableMaskColumnState>) stage.getScene().lookup("#table-detail-columns-table");
                assertNotNull(columnTable);
                assertEquals(1, columnTable.getItems().size());

                List<String> headers = columnTable.getColumns().stream().map(TableColumn::getText).toList();
                assertTrue(headers.contains("命中范围"));

                @SuppressWarnings("unchecked")
                TableColumn<TableMaskColumnState, String> scopeColumn = (TableColumn<TableMaskColumnState, String>) columnTable.getColumns().stream()
                        .filter(column -> "命中范围".equals(column.getText()))
                        .findFirst()
                        .orElseThrow();

                TableMaskColumnState row = columnTable.getItems().getFirst();
                assertEquals("table=BIZ_*;column=name", scopeColumn.getCellObservableValue(row).getValue());
                return null;
            });
        } finally {
            JavaFxRobotTestSupport.closeWindow(stage);
        }
    }

    private TableMaskOverview sampleOverview() {
        ColumnMetadata id = new ColumnMetadata("dbo", "users", "id", "BIGINT", 19, false, null);
        ColumnMetadata customerName = new ColumnMetadata("dbo", "users", "customer_name", "VARCHAR", 100, true, null);
        ColumnMetadata phoneNo = new ColumnMetadata("dbo", "users", "phone_no", "VARCHAR", 32, true, null);

        TableMaskColumnState idState = new TableMaskColumnState(id, RuleOrigin.DEFAULT_ALLOW, MaskMode.ALLOW, null, null, null, null, null, null, null, 1001L);
        TableMaskColumnState customerState = new TableMaskColumnState(customerName, RuleOrigin.DEFAULT_ALLOW, MaskMode.ALLOW, null, null, null, null, null, null, null, "Alice Zhang");
        TableMaskColumnState phoneState = new TableMaskColumnState(phoneNo, RuleOrigin.AUTO, MaskMode.MASK_TEMPLATE, null, null, null, "phone", null, null, null, "138****8000");

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", 1001L);
        row.put("CUSTOMER_NAME", "Alice Zhang");
        row.put("PHONE_NO", "138****8000");

        PreviewData previewData = new PreviewData(List.of("id", "customer_name", "phone_no"), List.of(row), 1);
        return new TableMaskOverview("dbo", "users", List.of(idState, customerState, phoneState), previewData);
    }

    private TableMaskOverview scopeOverview() {
        ColumnMetadata name = new ColumnMetadata("dbo", "BIZ_USER", "name", "VARCHAR", 100, true, null);
        TableMaskColumnState state = new TableMaskColumnState(
                name,
                RuleOrigin.AUTO,
                MaskMode.MASK_TEMPLATE,
                null,
                null,
                SensitiveType.NAME,
                "name",
                "table=BIZ_*;column=name",
                null,
                null,
                "T*m"
        );
        PreviewData previewData = new PreviewData(List.of("name"), List.of(Map.of("name", "T*m")), 1);
        return new TableMaskOverview("dbo", "BIZ_USER", List.of(state), previewData);
    }
}
