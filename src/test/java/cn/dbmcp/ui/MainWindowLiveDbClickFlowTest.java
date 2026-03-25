package cn.dbmcp.ui;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.TableMaskColumnState;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@EnabledOnOs(OS.WINDOWS)
class MainWindowLiveDbClickFlowTest {
    private static final Object SYSTEM_PROPERTY_LOCK = new Object();

    @BeforeAll
    static void startToolkit() throws Exception {
        JavaFxRobotTestSupport.ensureToolkitStarted();
    }

    @Test
    void liveDbFlowLoadsMetadataAndPreviewsTable() throws Exception {
        assumeTrue(Boolean.getBoolean("dbmcp.liveUiTest"), "set -Ddbmcp.liveUiTest=true to run the live DB UI flow");

        synchronized (SYSTEM_PROPERTY_LOCK) {
            LiveDbConfig config = LiveDbConfig.fromSystemProperties();
            assumeTrue(config.dbType() != DbType.SQL_SERVER || (config.database() != null && !config.database().isBlank()),
                    "set -Ddbmcp.liveUiDatabase for SQL Server live UI flow");
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-live-home", "navicat-live-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    long profileId = context.repository().saveConnection(new ConnectionDraft(
                            null,
                            "live-ui-" + config.dbType().name().toLowerCase(),
                            config.dbType(),
                            config.host(),
                            config.port(),
                            config.database(),
                            config.schema(),
                            config.username(),
                            config.password(),
                            config.extraOptions(),
                            true
                    ));

                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        String connectionName = "live-ui-" + config.dbType().name().toLowerCase();
                        String connectionSelector = "#nav-node-connection-" + NavigationEntry.sanitize(connectionName);
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup(connectionSelector) != null,
                                10,
                                "live connection node did not appear");

                        JavaFxRobotTestSupport.clickOn(harness.robot(), harness.stage(), connectionSelector);
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox") != null
                                                && harness.stage().getScene().lookup("#global-mcp-write-checkbox") != null
                                                && harness.stage().getScene().lookup("#profile-mcp-write-checkbox") != null
                                                && harness.stage().getScene().lookup("#generate-export-preview-button") != null
                                                && harness.stage().getScene().lookup("#close-window-button") == null,
                                10,
                                "connection info pane was not rendered");

                        CheckBox globalMcpWriteBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-write-checkbox");
                        CheckBox profileMcpWriteBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-write-checkbox");
                        assertNotNull(globalMcpWriteBox);
                        assertNotNull(profileMcpWriteBox);
                        assertFalse(globalMcpWriteBox.isSelected());
                        assertFalse(profileMcpWriteBox.isSelected());
                        assertFalse(profileMcpWriteBox.isDisable());
                        assertTrue(windowContainsText(harness.stage(), "validate_change_sql"));
                        assertTrue(windowContainsText(harness.stage(), "confirmed=true"));

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            CheckBox globalBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-write-checkbox");
                            CheckBox profileBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-write-checkbox");
                            assertNotNull(globalBox);
                            assertNotNull(profileBox);
                            globalBox.fire();
                            profileBox.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();
                        waitForMcpWriteEnabled(context, profileId, true, true);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            CheckBox globalBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-write-checkbox");
                            CheckBox profileBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-write-checkbox");
                            return globalBox != null
                                    && globalBox.isSelected()
                                    && profileBox != null
                                    && profileBox.isSelected();
                        }, 10, "mcp write checkboxes did not refresh to selected state");

                        CheckBox autoSensitiveMaskBox = (CheckBox) harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox");
                        assertNotNull(autoSensitiveMaskBox);
                        if (!autoSensitiveMaskBox.isSelected()) {
                            JavaFxRobotTestSupport.runOnFxThread(() -> {
                                CheckBox box = (CheckBox) harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox");
                                assertNotNull(box);
                                box.fire();
                                return null;
                            });
                            JavaFxRobotTestSupport.waitForFxEvents();
                        }
                        waitForAutoSensitiveMaskEnabled(context, profileId, true);

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            javafx.scene.control.Button button = (javafx.scene.control.Button) harness.stage().getScene().lookup("#generate-export-preview-button");
                            assertNotNull(button);
                            javafx.application.Platform.runLater(button::fire);
                            return null;
                        });
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            TextArea exportPreviewArea = findTextArea("#export-preview-dialog-area");
                            return exportPreviewArea != null
                                    && exportPreviewArea.getText().contains("DBMCP_PROFILE_ID")
                                    && containsExportConfig(exportPreviewArea.getText());
                        }, 10, "export preview dialog did not appear");

                        TextArea exportPreviewArea = JavaFxRobotTestSupport.runOnFxThread(() -> findTextArea("#export-preview-dialog-area"));
                        assertNotNull(exportPreviewArea);
                        assertTrue(exportPreviewArea.getText().contains("DBMCP_PROFILE_ID"));
                        Window exportPreviewWindow = findWindowContaining("#export-preview-dialog-area");
                        assertNotNull(exportPreviewWindow);
                        assertTrue(windowContainsText(exportPreviewWindow, "validate_change_sql"));
                        assertTrue(windowContainsText(exportPreviewWindow, "confirmed=true"));

                        JavaFxRobotTestSupport.closeWindowContaining("#export-preview-dialog-area");
                        JavaFxRobotTestSupport.waitUntil(() -> findTextArea("#export-preview-dialog-area") == null,
                                10,
                                "export preview dialog did not close");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), connectionSelector);
                        if (config.dbType() == DbType.SQL_SERVER) {
                            String catalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize(config.database());
                            JavaFxRobotTestSupport.waitUntil(() ->
                                            harness.stage().getScene().lookup(catalogSelector) != null,
                                    120,
                                    "catalog node did not appear");
                            JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), catalogSelector);
                        }
                        String schemaSelector = schemaSelector(config);
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup(schemaSelector) != null,
                                120,
                                "schema node did not appear");

                        expandSchemaTableCategory(harness, catalogNameFor(config), config.schema());
                        JavaFxRobotTestSupport.waitUntil(() -> hasTableTreeNode(harness, config.table()),
                                120,
                                "table node did not appear in navigation tree");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), schemaSelector);
                        String objectCardSelector = "#object-card-table-" + NavigationEntry.sanitize(config.table());
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup(objectCardSelector) != null,
                                120,
                                "object card did not appear in workspace");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), objectCardSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            TableView<?> columnTable = (TableView<?>) harness.stage().getScene().lookup("#table-detail-columns-table");
                            TableView<?> previewTable = (TableView<?>) harness.stage().getScene().lookup("#table-detail-preview-table");
                            return columnTable != null
                                    && !columnTable.getItems().isEmpty()
                                    && previewTable != null
                                    && previewTable.getItems().size() == config.expectedRows()
                                    && previewTableHasValues(previewTable);
                        }, 120, "table detail view did not load");

                        assertAutoMatchedColumns(harness, "PHONE_NO", "EMAIL");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            @SuppressWarnings("unchecked")
                            TableView<TableMaskColumnState> columnTable = (TableView<TableMaskColumnState>) harness.stage().getScene().lookup("#table-detail-columns-table");
                            TableMaskColumnState phoneColumn = columnTable.getItems().stream()
                                    .filter(state -> "PHONE_NO".equalsIgnoreCase(state.column().columnName()))
                                    .findFirst()
                                    .orElseThrow();
                            columnTable.getSelectionModel().select(phoneColumn);
                            columnTable.scrollTo(phoneColumn);
                            return null;
                        });

                        JavaFxRobotTestSupport.waitUntil(() -> {
                            Label originLabel = (Label) harness.stage().getScene().lookup("#column-rule-origin-label");
                            return originLabel != null && originLabel.getText().contains("自动匹配");
                        }, 10, "column inspector did not switch to PHONE_NO");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            @SuppressWarnings("unchecked")
                            ComboBox<MaskMode> modeBox = (ComboBox<MaskMode>) harness.stage().getScene().lookup("#column-rule-mode-box");
                            assertNotNull(modeBox);
                            modeBox.setValue(MaskMode.MASK_FIXED);
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();

                        JavaFxRobotTestSupport.clickAndType(harness.robot(), harness.stage(), "#column-rule-replacement-field", "TEL_MASK");
                        JavaFxRobotTestSupport.clickOn(harness.robot(), harness.stage(), "#column-rule-save-button");

                        JavaFxRobotTestSupport.waitUntil(() -> {
                            @SuppressWarnings("unchecked")
                            TableView<Map<String, Object>> previewTable = (TableView<Map<String, Object>>) harness.stage().getScene().lookup("#table-detail-preview-table");
                            if (previewTable == null || previewTable.getItems().isEmpty()) {
                                return false;
                            }
                            Map<String, Object> firstRow = previewTable.getItems().getFirst();
                            return "TEL_MASK".equals(valueByColumnIgnoreCase(firstRow, "PHONE_NO"));
                        }, 30, "preview table did not refresh after saving manual rule");

                        Label originLabel = (Label) harness.stage().getScene().lookup("#column-rule-origin-label");
                        assertNotNull(originLabel);
                        assertTrue(originLabel.getText().contains("手工规则"));
                    } finally {
                        JavaFxRobotTestSupport.closeWindow(harness.stage());
                    }
                }
            } finally {
                if (originalUserDataDir == null) {
                    System.clearProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
                } else {
                    System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, originalUserDataDir);
                }
            }
        }
    }

    private void assertAutoMatchedColumns(JavaFxRobotTestSupport.StageHarness harness,
                                          String firstColumn,
                                          String secondColumn) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            @SuppressWarnings("unchecked")
            TableView<TableMaskColumnState> columnTable = (TableView<TableMaskColumnState>) harness.stage().getScene().lookup("#table-detail-columns-table");
            TableMaskColumnState first = columnTable.getItems().stream()
                    .filter(state -> firstColumn.equalsIgnoreCase(state.column().columnName()))
                    .findFirst()
                    .orElseThrow();
            TableMaskColumnState second = columnTable.getItems().stream()
                    .filter(state -> secondColumn.equalsIgnoreCase(state.column().columnName()))
                    .findFirst()
                    .orElseThrow();
            assertEquals(RuleOrigin.AUTO, first.ruleOrigin());
            assertEquals(RuleOrigin.AUTO, second.ruleOrigin());
            assertTrue(String.valueOf(first.sampleMaskedValue()).contains("****"));
            String maskedEmail = String.valueOf(second.sampleMaskedValue());
            assertTrue(maskedEmail.contains("@e"));
            assertTrue(maskedEmail.contains(".com"));
            assertTrue(maskedEmail.contains("*"));
            return null;
        });
    }

    private static void expandSchemaTableCategory(JavaFxRobotTestSupport.StageHarness harness,
                                                  String catalogName,
                                                  String schemaName) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            @SuppressWarnings("unchecked")
            TreeView<NavigationEntry> tree = (TreeView<NavigationEntry>) harness.stage().getScene().lookup("#navigation-tree");
            TreeItem<NavigationEntry> schemaItem = findTreeItem(tree.getRoot(), entry ->
                    entry.kind() == NavigationKind.SCHEMA
                            && equalsIgnoreCaseNullable(catalogName, entry.catalogName())
                            && schemaName.equalsIgnoreCase(entry.schemaName()));
            assertNotNull(schemaItem);
            schemaItem.setExpanded(true);

            TreeItem<NavigationEntry> tableCategoryItem = findTreeItem(schemaItem, entry ->
                    entry.kind() == NavigationKind.CATEGORY
                            && equalsIgnoreCaseNullable(catalogName, entry.catalogName())
                            && schemaName.equalsIgnoreCase(entry.schemaName())
                            && "TABLE".equalsIgnoreCase(entry.objectType()));
            assertNotNull(tableCategoryItem);
            tableCategoryItem.setExpanded(true);
            return null;
        });
    }

    private static String schemaSelector(LiveDbConfig config) {
        return "#nav-node-schema-"
                + NavigationEntry.sanitize(catalogNameFor(config))
                + "-"
                + NavigationEntry.sanitize(config.schema());
    }

    private static String catalogNameFor(LiveDbConfig config) {
        return config.dbType() == DbType.SQL_SERVER ? config.database() : null;
    }

    private static boolean equalsIgnoreCaseNullable(String expected, String actual) {
        if (expected == null) {
            return actual == null;
        }
        return actual != null && expected.equalsIgnoreCase(actual);
    }

    private static boolean hasTableTreeNode(JavaFxRobotTestSupport.StageHarness harness, String tableName) {
        @SuppressWarnings("unchecked")
        TreeView<NavigationEntry> tree = (TreeView<NavigationEntry>) harness.stage().getScene().lookup("#navigation-tree");
        if (tree == null || tree.getRoot() == null) {
            return false;
        }
        return findTreeItem(tree.getRoot(), entry ->
                entry.kind() == NavigationKind.OBJECT
                        && "TABLE".equalsIgnoreCase(entry.objectType())
                        && tableName.equalsIgnoreCase(entry.objectName())) != null;
    }

    private static boolean previewTableHasValues(TableView<?> previewTable) {
        if (previewTable.getItems().isEmpty()) {
            return false;
        }
        Object firstItem = previewTable.getItems().getFirst();
        if (!(firstItem instanceof Map<?, ?> rawRow)) {
            return false;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> firstRow = (Map<String, Object>) rawRow;
        Object idValue = valueByColumnIgnoreCase(firstRow, "ID");
        Object customerValue = valueByColumnIgnoreCase(firstRow, "CUSTOMER_NAME");
        return idValue != null
                && customerValue != null
                && !String.valueOf(idValue).isBlank()
                && !String.valueOf(customerValue).isBlank();
    }

    private static Object valueByColumnIgnoreCase(Map<String, Object> row, String columnName) {
        if (row == null || columnName == null) {
            return null;
        }
        if (row.containsKey(columnName)) {
            return row.get(columnName);
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String key = entry.getKey();
            if (key != null && key.equalsIgnoreCase(columnName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static TreeItem<NavigationEntry> findTreeItem(TreeItem<NavigationEntry> item,
                                                          Predicate<NavigationEntry> predicate) {
        if (item == null) {
            return null;
        }
        NavigationEntry entry = item.getValue();
        if (entry != null && predicate.test(entry)) {
            return item;
        }
        for (TreeItem<NavigationEntry> child : item.getChildren()) {
            TreeItem<NavigationEntry> found = findTreeItem(child, predicate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static TextArea findTextArea(String selector) {
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage stage && stage.isShowing() && stage.getScene() != null) {
                if (stage.getScene().lookup(selector) instanceof TextArea textArea) {
                    return textArea;
                }
            }
        }
        return null;
    }

    private static boolean containsExportConfig(String text) {
        return text != null
                && (text.contains("\"mcpServers\"") || text.contains("[mcp_servers.dbmcp]"));
    }

    private static void waitForAutoSensitiveMaskEnabled(AppContext context, long profileId, boolean expectedValue) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (context.repository().loadAutoSensitiveMaskEnabled(profileId) == expectedValue) {
                return;
            }
            Thread.sleep(100);
        }
        assertTrue(context.repository().loadAutoSensitiveMaskEnabled(profileId) == expectedValue);
    }

    private static void waitForMcpWriteEnabled(AppContext context,
                                               long profileId,
                                               boolean expectedGlobalValue,
                                               boolean expectedProfileValue) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            boolean globalValue = context.repository().loadAppSettings("mvn").mcpWriteEnabled();
            boolean profileValue = context.repository().loadMcpWriteEnabled(profileId);
            if (globalValue == expectedGlobalValue && profileValue == expectedProfileValue) {
                return;
            }
            Thread.sleep(100);
        }
        assertTrue(context.repository().loadAppSettings("mvn").mcpWriteEnabled() == expectedGlobalValue);
        assertTrue(context.repository().loadMcpWriteEnabled(profileId) == expectedProfileValue);
    }

    private record LiveDbConfig(DbType dbType,
                                String host,
                                int port,
                                String database,
                                String schema,
                                String username,
                                String password,
                                String extraOptions,
                                String table,
                                int expectedRows) {
        private static LiveDbConfig fromSystemProperties() {
            return new LiveDbConfig(
                    DbType.valueOf(System.getProperty("dbmcp.liveUiDbType", "DAMENG").trim().toUpperCase()),
                    System.getProperty("dbmcp.liveUiHost", "192.168.141.128").trim(),
                    Integer.parseInt(System.getProperty("dbmcp.liveUiPort", "5236").trim()),
                    blankToNull(System.getProperty("dbmcp.liveUiDatabase")),
                    System.getProperty("dbmcp.liveUiSchema", "SYSDBA").trim(),
                    System.getProperty("dbmcp.liveUiUsername", "SYSDBA").trim(),
                    System.getProperty("dbmcp.liveUiPassword", "Dbmcp123"),
                    blankToNull(System.getProperty("dbmcp.liveUiExtraOptions")),
                    System.getProperty("dbmcp.liveUiTable", "DBMCP_UI_PREVIEW_SAMPLE").trim(),
                    Integer.parseInt(System.getProperty("dbmcp.liveUiExpectedRows", "3").trim())
            );
        }

        private static String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    private static Window findWindowContaining(String selector) {
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage stage && stage.isShowing() && stage.getScene() != null
                    && stage.getScene().lookup(selector) != null) {
                return stage;
            }
        }
        return null;
    }

    private static boolean windowContainsText(Window window, String text) {
        if (!(window instanceof Stage stage) || !stage.isShowing() || stage.getScene() == null) {
            return false;
        }
        return nodeContainsText(stage.getScene().getRoot(), text);
    }

    private static boolean nodeContainsText(Node node, String text) {
        if (node == null || text == null || text.isBlank()) {
            return false;
        }
        if (node instanceof Labeled labeled) {
            String value = labeled.getText();
            if (value != null && value.contains(text)) {
                return true;
            }
        }
        if (node instanceof TextInputControl inputControl) {
            String value = inputControl.getText();
            if (value != null && value.contains(text)) {
                return true;
            }
        }
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                if (nodeContainsText(child, text)) {
                    return true;
                }
            }
        }
        return false;
    }
}
