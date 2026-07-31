package cn.dbmcp.ui;

import cn.dbmcp.app.AppContext;
import cn.dbmcp.core.adapter.DatabaseAdapter;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import cn.dbmcp.core.model.SchemaMetadata;
import cn.dbmcp.core.model.TableMetadata;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainWindowSmokeTest {
    private static final Object SYSTEM_PROPERTY_LOCK = new Object();

    @BeforeAll
    static void startToolkit() throws Exception {
        JavaFxRobotTestSupport.ensureToolkitStarted();
    }

    @Test
    void mainWindowRobotFlowCreatesProfileBuildsExportPreviewAndPersistsToggle() throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-smoke-home", "navicat-shell-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    long profileId = context.repository().saveConnection(new ConnectionDraft(
                            null,
                            "robotsql01",
                            DbType.SQL_SERVER,
                            "127.0.0.1",
                            1433,
                            "master",
                            "dbo",
                            "dbmcp",
                            "dbmcp123",
                            null,
                            true
                    ));
                    context.updateSettings(context.settings().withActiveProfileId(profileId));
                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        String connectionNodeSelector = "#nav-node-connection-" + NavigationEntry.sanitize("robotsql01");
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup(connectionNodeSelector) != null,
                                10,
                                "saved connection node did not appear");

                        JavaFxRobotTestSupport.clickOn(harness.robot(), harness.stage(), connectionNodeSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            return harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox") != null
                                    && harness.stage().getScene().lookup("#global-mcp-query-checkbox") != null
                                    && harness.stage().getScene().lookup("#profile-mcp-query-checkbox") != null
                                    && harness.stage().getScene().lookup("#global-mcp-write-checkbox") != null
                                    && harness.stage().getScene().lookup("#profile-mcp-write-checkbox") != null
                                    && harness.stage().getScene().lookup("#export-target-box") != null
                                    && harness.stage().getScene().lookup("#generate-export-preview-button") != null
                                    && harness.stage().getScene().lookup("#close-window-button") == null;
                        }, 10, "connection info pane was not rendered");

                        ConnectionProfile savedProfile = context.repository().findProfiles().getFirst();
                        assertNotNull(savedProfile);
                        assertTrue(savedProfile.name().equalsIgnoreCase("robotsql01"));

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            CheckBox box = (CheckBox) harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox");
                            assertNotNull(box);
                            box.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();
                        waitForAutoSensitiveMaskEnabled(context, savedProfile.id(), true);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            CheckBox box = (CheckBox) harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox");
                            return box != null && box.isSelected();
                        }, 10, "auto sensitive mask checkbox did not refresh to selected state");

                        CheckBox autoSensitiveMaskBox = (CheckBox) harness.stage().getScene().lookup("#auto-sensitive-mask-checkbox");
                        assertNotNull(autoSensitiveMaskBox);
                        assertTrue(autoSensitiveMaskBox.isSelected());

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            CheckBox globalBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-query-checkbox");
                            CheckBox profileBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-query-checkbox");
                            assertNotNull(globalBox);
                            assertNotNull(profileBox);
                            globalBox.fire();
                            profileBox.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();
                        waitForMcpQueryEnabled(context, savedProfile.id(), true, true);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            CheckBox globalBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-query-checkbox");
                            CheckBox profileBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-query-checkbox");
                            return globalBox != null
                                    && globalBox.isSelected()
                                    && profileBox != null
                                    && profileBox.isSelected();
                        }, 10, "mcp query checkboxes did not refresh to selected state");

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
                        waitForMcpWriteEnabled(context, savedProfile.id(), true, true);
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            CheckBox globalBox = (CheckBox) harness.stage().getScene().lookup("#global-mcp-write-checkbox");
                            CheckBox profileBox = (CheckBox) harness.stage().getScene().lookup("#profile-mcp-write-checkbox");
                            return globalBox != null
                                    && globalBox.isSelected()
                                    && profileBox != null
                                    && profileBox.isSelected();
                        }, 10, "mcp write checkboxes did not refresh to selected state");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            javafx.scene.control.Button button = (javafx.scene.control.Button) harness.stage().getScene().lookup("#generate-export-preview-button");
                            assertNotNull(button);
                            Platform.runLater(button::fire);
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
                        assertTrue(containsExportConfig(exportPreviewArea.getText()));

                        JavaFxRobotTestSupport.closeWindowContaining("#export-preview-dialog-area");
                        JavaFxRobotTestSupport.waitUntil(() -> findTextArea("#export-preview-dialog-area") == null,
                                10,
                                "export preview dialog did not close");
                        assertTrue(harness.stage().isShowing());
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

    @Test
    void sqlServerBlankDatabaseShowsBusinessCatalogsAndToggleRevealsSystemObjects() throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-smoke-home", "sqlserver-catalog-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    installAdapter(context, DbType.SQL_SERVER, new FakeSqlServerAdapter());
                    long profileId = context.repository().saveConnection(new ConnectionDraft(
                            null,
                            "sqlserver-catalog-browse",
                            DbType.SQL_SERVER,
                            "127.0.0.1",
                            1433,
                            null,
                            "dbo",
                            "dbmcp",
                            "dbmcp123",
                            null,
                            true
                    ));
                    context.updateSettings(context.settings().withActiveProfileId(profileId));

                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        String connectionNodeSelector = "#nav-node-connection-" + NavigationEntry.sanitize("sqlserver-catalog-browse");
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(connectionNodeSelector) != null,
                                10,
                                "sql server browse connection node did not appear");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), connectionNodeSelector);
                        String appCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("appdb");
                        String reportCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("reportdb");
                        String masterCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("master");
                        JavaFxRobotTestSupport.waitUntil(() ->
                                        harness.stage().getScene().lookup(appCatalogSelector) != null
                                                && harness.stage().getScene().lookup(reportCatalogSelector) != null,
                                10,
                                "business catalog nodes did not appear");
                        assertTrue(harness.stage().getScene().lookup(masterCatalogSelector) == null);

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), appCatalogSelector);
                        String dboSchemaSelector = "#nav-node-schema-" + NavigationEntry.sanitize("appdb") + "-" + NavigationEntry.sanitize("dbo");
                        String sysSchemaSelector = "#nav-node-schema-" + NavigationEntry.sanitize("appdb") + "-" + NavigationEntry.sanitize("sys");
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(dboSchemaSelector) != null,
                                20,
                                "business schema node did not appear");
                        assertTrue(harness.stage().getScene().lookup(sysSchemaSelector) == null);

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            CheckBox checkBox = (CheckBox) harness.stage().getScene().lookup("#show-system-objects-checkbox");
                            assertNotNull(checkBox);
                            checkBox.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();
                        JavaFxRobotTestSupport.waitUntil(() -> context.repository().loadAppSettings("mvn").showSystemObjects(),
                                10,
                                "show system objects setting was not persisted");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), connectionNodeSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(masterCatalogSelector) != null,
                                10,
                                "system catalog node did not appear after enabling toggle");
                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), appCatalogSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(sysSchemaSelector) != null,
                                10,
                                "system schema node did not appear after enabling toggle");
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

    @Test
    void sqlServerFixedDatabaseShowsOnlyConfiguredCatalog() throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-smoke-home", "sqlserver-fixed-catalog-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    installAdapter(context, DbType.SQL_SERVER, new FakeSqlServerAdapter());
                    context.repository().saveConnection(new ConnectionDraft(
                            null,
                            "sqlserver-fixed-db",
                            DbType.SQL_SERVER,
                            "127.0.0.1",
                            1433,
                            "appdb",
                            "dbo",
                            "dbmcp",
                            "dbmcp123",
                            null,
                            true
                    ));

                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        String connectionNodeSelector = "#nav-node-connection-" + NavigationEntry.sanitize("sqlserver-fixed-db");
                        String appCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("appdb");
                        String reportCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("reportdb");
                        String masterCatalogSelector = "#nav-node-catalog-" + NavigationEntry.sanitize("master");
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(connectionNodeSelector) != null,
                                10,
                                "fixed sql server connection node did not appear");

                        JavaFxRobotTestSupport.doubleClickOn(harness.robot(), harness.stage(), connectionNodeSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(appCatalogSelector) != null,
                                10,
                                "configured catalog node did not appear");
                        assertTrue(harness.stage().getScene().lookup(reportCatalogSelector) == null);
                        assertTrue(harness.stage().getScene().lookup(masterCatalogSelector) == null);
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

    @Test
    void toolStripOpensConnectionDialogWithAdaptiveDbTypeDefaults() throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-smoke-home", "connection-dialog-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            javafx.scene.control.Button button = (javafx.scene.control.Button) findNode("#new-connection-button");
                            assertNotNull(button);
                            button.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();
                        JavaFxRobotTestSupport.waitUntil(
                                () -> findNode("#connection-editor-dialog-pane") != null,
                                10,
                                "connection dialog did not open from tool strip"
                        );

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            @SuppressWarnings("unchecked")
                            ComboBox<DbType> box = (ComboBox<DbType>) findNode("#connection-db-type-box");
                            assertNotNull(box);
                            box.getSelectionModel().select(DbType.ORACLE);
                            return null;
                        });
                        JavaFxRobotTestSupport.waitForFxEvents();

                        JavaFxRobotTestSupport.waitUntil(() -> {
                            TextField portField = (TextField) findNode("#connection-port-field");
                            TextField databaseField = (TextField) findNode("#connection-database-field");
                            Node databaseLabel = findNode("#connection-database-label");
                            return portField != null
                                    && "1521".equals(portField.getText())
                                    && databaseField != null
                                    && "例如 FREEPDB1".equals(databaseField.getPromptText())
                                    && databaseLabel instanceof javafx.scene.control.Label label
                                    && "服务名".equals(label.getText());
                        }, 10, "connection dialog did not adapt fields after db type change");

                        JavaFxRobotTestSupport.closeWindowContaining("#connection-editor-dialog-pane");
                        JavaFxRobotTestSupport.waitUntil(
                                () -> findNode("#connection-editor-dialog-pane") == null,
                                10,
                                "connection dialog did not close"
                        );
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

    @Test
    void sensitiveKeywordDialogKeepsOpenWhenScopeRuleIsInvalid() throws Exception {
        synchronized (SYSTEM_PROPERTY_LOCK) {
            String originalUserDataDir = System.getProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY);
            Path userDataDir = Path.of("target", "ui-smoke-home", "scope-dialog-" + System.nanoTime()).toAbsolutePath();
            try {
                Files.createDirectories(userDataDir);
                System.setProperty(JavaFxRobotTestSupport.USER_DATA_DIR_PROPERTY, userDataDir.toString());
                try (AppContext context = AppContext.create()) {
                    long profileId = context.repository().saveConnection(new ConnectionDraft(
                            null,
                            "scopecheck01",
                            DbType.SQL_SERVER,
                            "127.0.0.1",
                            1433,
                            "master",
                            "dbo",
                            "dbmcp",
                            "dbmcp123",
                            null,
                            true
                    ));
                    context.updateSettings(context.settings().withActiveProfileId(profileId));
                    JavaFxRobotTestSupport.StageHarness harness = JavaFxRobotTestSupport.openMainWindow(context);
                    try {
                        String connectionNodeSelector = "#nav-node-connection-" + NavigationEntry.sanitize("scopecheck01");
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup(connectionNodeSelector) != null,
                                10,
                                "saved connection node did not appear");
                        JavaFxRobotTestSupport.clickOn(harness.robot(), harness.stage(), connectionNodeSelector);
                        JavaFxRobotTestSupport.waitUntil(() -> harness.stage().getScene().lookup("#edit-sensitive-keywords-button") != null,
                                10,
                                "connection info pane did not render keyword editor button");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            javafx.scene.control.Button button = (javafx.scene.control.Button) findNode("#edit-sensitive-keywords-button");
                            assertNotNull(button);
                            Platform.runLater(button::fire);
                            return null;
                        });
                        JavaFxRobotTestSupport.waitUntil(() -> findNode("#sensitive-scope-rules-area-name") != null,
                                10,
                                "sensitive keyword dialog did not open");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            CheckBox scopeOnlyBox = (CheckBox) findNode("#sensitive-scope-only-checkbox-name");
                            TextArea scopeRulesArea = (TextArea) findNode("#sensitive-scope-rules-area-name");
                            assertNotNull(scopeOnlyBox);
                            assertTrue(scopeOnlyBox.isSelected());
                            assertNotNull(scopeRulesArea);
                            assertTrue(scopeRulesArea.getText().contains("table=BIZ_*;column=name"));
                            return null;
                        });

                        JavaFxRobotTestSupport.clickAndType(harness.robot(), harness.stage(), "#sensitive-scope-rules-area-name", "not-a-rule");
                        JavaFxRobotTestSupport.clickOn(harness.robot(), harness.stage(), "#save-sensitive-keywords-button");

                        JavaFxRobotTestSupport.waitUntil(() -> countSecondaryWindows(harness.stage()) >= 2,
                                10,
                                "invalid scope rule warning did not appear");
                        closeSecondaryWindowWithoutSelector(harness.stage(), "#sensitive-scope-rules-area-name");
                        JavaFxRobotTestSupport.waitUntil(() -> findNode("#sensitive-scope-rules-area-name") != null,
                                10,
                                "sensitive keyword dialog closed after invalid scope rule");

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            TextArea scopeRulesArea = (TextArea) findNode("#sensitive-scope-rules-area-name");
                            assertNotNull(scopeRulesArea);
                            assertTrue("not-a-rule".equals(scopeRulesArea.getText()));
                            return null;
                        });

                        JavaFxRobotTestSupport.runOnFxThread(() -> {
                            javafx.scene.control.Button button = (javafx.scene.control.Button) findNode("#restore-sensitive-keywords-button");
                            assertNotNull(button);
                            button.fire();
                            return null;
                        });
                        JavaFxRobotTestSupport.waitUntil(() -> {
                            CheckBox scopeOnlyBox = (CheckBox) findNode("#sensitive-scope-only-checkbox-name");
                            TextArea scopeRulesArea = (TextArea) findNode("#sensitive-scope-rules-area-name");
                            return scopeOnlyBox != null
                                    && scopeOnlyBox.isSelected()
                                    && scopeRulesArea != null
                                    && scopeRulesArea.getText().contains("table=BIZ_*;column=name");
                        }, 10, "restore defaults did not repopulate NAME scope settings");

                        JavaFxRobotTestSupport.closeWindowContaining("#sensitive-scope-rules-area-name");
                        JavaFxRobotTestSupport.waitUntil(() -> findNode("#sensitive-scope-rules-area-name") == null,
                                10,
                                "sensitive keyword dialog did not close");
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

    private void waitForAutoSensitiveMaskEnabled(AppContext context, long profileId, boolean expectedValue) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (context.repository().loadAutoSensitiveMaskEnabled(profileId) == expectedValue) {
                return;
            }
            Thread.sleep(100);
        }
        assertTrue(context.repository().loadAutoSensitiveMaskEnabled(profileId) == expectedValue);
    }

    private void waitForMcpWriteEnabled(AppContext context,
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

    private void waitForMcpQueryEnabled(AppContext context,
                                        long profileId,
                                        boolean expectedGlobalValue,
                                        boolean expectedProfileValue) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            boolean globalValue = context.repository().loadAppSettings("mvn").mcpQueryEnabled();
            boolean profileValue = context.repository().loadMcpQueryEnabled(profileId);
            if (globalValue == expectedGlobalValue && profileValue == expectedProfileValue) {
                return;
            }
            Thread.sleep(100);
        }
        assertTrue(context.repository().loadAppSettings("mvn").mcpQueryEnabled() == expectedGlobalValue);
        assertTrue(context.repository().loadMcpQueryEnabled(profileId) == expectedProfileValue);
    }

    private static int countSecondaryWindows(Stage primaryStage) {
        int count = 0;
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage stage && stage.isShowing() && stage != primaryStage) {
                count++;
            }
        }
        return count;
    }

    private static void closeSecondaryWindowWithoutSelector(Stage primaryStage, String keepSelector) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            for (Window window : Window.getWindows()) {
                if (window instanceof Stage stage && stage.isShowing() && stage != primaryStage && stage.getScene() != null) {
                    if (stage.getScene().lookup(keepSelector) == null) {
                        stage.close();
                        break;
                    }
                }
            }
            return null;
        });
        JavaFxRobotTestSupport.waitForFxEvents();
    }

    private static void installAdapter(AppContext context, DbType dbType, DatabaseAdapter adapter) throws Exception {
        Field connectionServiceField = AppContext.class.getDeclaredField("connectionService");
        connectionServiceField.setAccessible(true);
        Object connectionService = connectionServiceField.get(context);

        Field adapterFactoryField = connectionService.getClass().getDeclaredField("adapterFactory");
        adapterFactoryField.setAccessible(true);
        DatabaseAdapterFactory adapterFactory = (DatabaseAdapterFactory) adapterFactoryField.get(connectionService);

        Field adaptersField = DatabaseAdapterFactory.class.getDeclaredField("adapters");
        adaptersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<DbType, DatabaseAdapter> adapters = (Map<DbType, DatabaseAdapter>) adaptersField.get(adapterFactory);
        adapters.put(dbType, adapter);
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

    private static Node findNode(String selector) {
        for (Window window : Window.getWindows()) {
            if (window instanceof Stage stage && stage.isShowing() && stage.getScene() != null) {
                Node node = stage.getScene().lookup(selector);
                if (node != null) {
                    return node;
                }
            }
        }
        return null;
    }

    private static boolean containsExportConfig(String text) {
        return text != null
                && (text.contains("\"mcpServers\"") || text.contains("[mcp_servers.dbmcp]"));
    }

    private static final class FakeSqlServerAdapter implements DatabaseAdapter {
        @Override
        public DbType type() {
            return DbType.SQL_SERVER;
        }

        @Override
        public String testConnection(ConnectionDraft draft) {
            return "SQL Server stub";
        }

        @Override
        public List<String> loadCatalogs(ConnectionDraft draft) {
            if (draft.databaseName() != null && !draft.databaseName().isBlank()) {
                return List.of(draft.databaseName().trim());
            }
            return List.of("master", "msdb", "appdb", "reportdb");
        }

        @Override
        public List<SchemaMetadata> loadSchemas(ConnectionDraft draft) {
            String databaseName = draft.databaseName() == null ? "" : draft.databaseName().trim().toLowerCase();
            return switch (databaseName) {
                case "appdb" -> List.of(
                        new SchemaMetadata("appdb", "dbo"),
                        new SchemaMetadata("appdb", "sys"),
                        new SchemaMetadata("appdb", "guest"),
                        new SchemaMetadata("appdb", "db_owner")
                );
                case "reportdb" -> List.of(
                        new SchemaMetadata("reportdb", "dbo"),
                        new SchemaMetadata("reportdb", "reporting")
                );
                case "master" -> List.of(
                        new SchemaMetadata("master", "dbo"),
                        new SchemaMetadata("master", "sys")
                );
                case "msdb" -> List.of(
                        new SchemaMetadata("msdb", "dbo"),
                        new SchemaMetadata("msdb", "sys")
                );
                default -> List.of(new SchemaMetadata(blankDatabaseName(draft), "dbo"));
            };
        }

        @Override
        public List<TableMetadata> loadTables(ConnectionDraft draft, String schemaName) {
            return List.of(new TableMetadata(schemaName, "users", "TABLE", null));
        }

        @Override
        public List<ColumnMetadata> loadColumns(ConnectionDraft draft, String schemaName, String tableName) {
            return List.of();
        }

        @Override
        public List<Map<String, Object>> previewRows(ConnectionDraft draft, String schemaName, String tableName, int limit) {
            return List.of();
        }

        private String blankDatabaseName(ConnectionDraft draft) {
            return draft.databaseName() == null || draft.databaseName().isBlank() ? "appdb" : draft.databaseName().trim();
        }
    }
}
