package cn.dbmcp.ui;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.DbType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextInputControl;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectionEditorDialogTest {
    @BeforeAll
    static void startToolkit() throws Exception {
        JavaFxRobotTestSupport.ensureToolkitStarted();
    }

    @Test
    void testActionKeepsDialogOpenAndRetainsDraftValues() throws Exception {
        Stage ownerStage = openOwnerStage();
        AtomicReference<ConnectionEditorDialog> dialogRef = new AtomicReference<>();
        AtomicReference<ConnectionDraft> testedDraft = new AtomicReference<>();
        AtomicReference<String> warningMessage = new AtomicReference<>();

        try {
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                ConnectionEditorDialog dialog = new ConnectionEditorDialog(ownerStage, null, null);
                dialog.bindTestAction(
                        this::validateRequiredFields,
                        testedDraft::set,
                        (header, message) -> warningMessage.set(header + ":" + message)
                );
                dialog.bindSaveAction(
                        this::validateRequiredFields,
                        draft -> {
                        },
                        (header, message) -> warningMessage.set(header + ":" + message)
                );
                dialog.show();
                dialogRef.set(dialog);
                return null;
            });

            JavaFxRobotTestSupport.waitUntil(
                    () -> dialogRef.get() != null && dialogRef.get().isShowing(),
                    10,
                    "connection editor dialog did not appear"
            );

            setText("#connection-name-field", "dialog-test");
            setText("#connection-username-field", "dbmcp");
            setText("#connection-password-field", "dbmcp123");
            fireButton("#test-connection-button");

            JavaFxRobotTestSupport.waitUntil(
                    () -> testedDraft.get() != null,
                    10,
                    "test action was not invoked"
            );

            assertTrue(dialogRef.get().isShowing());
            assertEquals("dialog-test", testedDraft.get().name());
            assertEquals("dbmcp", testedDraft.get().username());
            assertEquals("dbmcp123", testedDraft.get().password());
            assertEquals(null, warningMessage.get());

            ConnectionDraft currentDraft = JavaFxRobotTestSupport.runOnFxThread(() -> dialogRef.get().readDraft());
            assertEquals("dialog-test", currentDraft.name());
            assertEquals("dbmcp", currentDraft.username());
            assertEquals("dbmcp123", currentDraft.password());
        } finally {
            closeDialogIfNeeded(dialogRef.get());
            JavaFxRobotTestSupport.closeWindow(ownerStage);
        }
    }

    @Test
    void saveActionKeepsDialogOpenOnValidationFailureAndClosesOnSuccess() throws Exception {
        Stage ownerStage = openOwnerStage();
        AtomicReference<ConnectionEditorDialog> dialogRef = new AtomicReference<>();
        AtomicInteger saveCalls = new AtomicInteger();
        AtomicReference<String> warningMessage = new AtomicReference<>();

        try {
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                ConnectionEditorDialog dialog = new ConnectionEditorDialog(ownerStage, null, null);
                dialog.bindTestAction(
                        this::validateRequiredFields,
                        draft -> {
                        },
                        (header, message) -> warningMessage.set(header + ":" + message)
                );
                dialog.bindSaveAction(
                        this::validateRequiredFields,
                        draft -> {
                            saveCalls.incrementAndGet();
                            dialog.close();
                        },
                        (header, message) -> warningMessage.set(header + ":" + message)
                );
                dialog.show();
                dialogRef.set(dialog);
                return null;
            });

            JavaFxRobotTestSupport.waitUntil(
                    () -> dialogRef.get() != null && dialogRef.get().isShowing(),
                    10,
                    "connection editor dialog did not appear"
            );

            setText("#connection-username-field", "dbmcp");
            setText("#connection-password-field", "dbmcp123");
            fireButton("#save-connection-button");

            JavaFxRobotTestSupport.waitUntil(
                    () -> warningMessage.get() != null,
                    10,
                    "validation warning was not raised"
            );

            assertTrue(dialogRef.get().isShowing());
            assertEquals(0, saveCalls.get());
            assertTrue(warningMessage.get().contains("名称"));

            setText("#connection-name-field", "dialog-save");
            fireButton("#save-connection-button");

            JavaFxRobotTestSupport.waitUntil(
                    () -> saveCalls.get() == 1,
                    10,
                    "save action was not invoked"
            );

            assertFalse(dialogRef.get().isShowing());
        } finally {
            closeDialogIfNeeded(dialogRef.get());
            JavaFxRobotTestSupport.closeWindow(ownerStage);
        }
    }

    @Test
    void dbTypeChangeUsesSmartDefaultsWithoutClobberingCustomValues() throws Exception {
        Stage ownerStage = openOwnerStage();
        AtomicReference<ConnectionEditorDialog> dialogRef = new AtomicReference<>();

        try {
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                ConnectionEditorDialog dialog = new ConnectionEditorDialog(ownerStage, null, null);
                dialog.show();
                dialogRef.set(dialog);
                return null;
            });

            JavaFxRobotTestSupport.waitUntil(
                    () -> dialogRef.get() != null && dialogRef.get().isShowing(),
                    10,
                    "connection editor dialog did not appear"
            );

            assertEquals("数据库名", readLabelText("#connection-database-label"));
            assertEquals("1433", readText("#connection-port-field"));

            selectDbType(DbType.ORACLE);
            assertEquals("1521", readText("#connection-port-field"));
            assertEquals("服务名", readLabelText("#connection-database-label"));
            assertEquals("例如 FREEPDB1", readPrompt("#connection-database-field"));

            selectDbType(DbType.MYSQL);
            assertEquals("3306", readText("#connection-port-field"));

            selectDbType(DbType.POSTGRESQL);
            assertEquals("5432", readText("#connection-port-field"));

            selectDbType(DbType.KINGBASE_ES);
            assertEquals("54321", readText("#connection-port-field"));

            setText("#connection-port-field", "9911");
            selectDbType(DbType.DAMENG);
            assertEquals("9911", readText("#connection-port-field"));
            assertEquals("实例名", readLabelText("#connection-database-label"));

            setText("#connection-schema-field", "");
            selectDbType(DbType.SQL_SERVER);
            assertEquals("dbo", readText("#connection-schema-field"));
            assertEquals("\u53ef\u7559\u7a7a\uff1b\u7559\u7a7a\u65f6\u5148\u6d4f\u89c8\u5f53\u524d\u8d26\u53f7\u53ef\u8bbf\u95ee\u7684\u6570\u636e\u5e93\uff0c\u586b\u5199\u540e\u56fa\u5b9a\u6d4f\u89c8\u8be5\u6570\u636e\u5e93", readPrompt("#connection-database-field"));

            selectDbType(DbType.ORACLE);
            assertEquals("", readText("#connection-schema-field"));

            setText("#connection-schema-field", "custom_schema");
            selectDbType(DbType.SQL_SERVER);
            assertEquals("custom_schema", readText("#connection-schema-field"));
        } finally {
            closeDialogIfNeeded(dialogRef.get());
            JavaFxRobotTestSupport.closeWindow(ownerStage);
        }
    }

    @Test
    void noSqlDbTypesHideSchemaFieldAndAllowBlankCredentials() throws Exception {
        Stage ownerStage = openOwnerStage();
        AtomicReference<ConnectionEditorDialog> dialogRef = new AtomicReference<>();

        try {
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                ConnectionEditorDialog dialog = new ConnectionEditorDialog(ownerStage, null, null);
                dialog.show();
                dialogRef.set(dialog);
                return null;
            });

            JavaFxRobotTestSupport.waitUntil(
                    () -> dialogRef.get() != null && dialogRef.get().isShowing(),
                    10,
                    "connection editor dialog did not appear"
            );

            selectDbType(DbType.MONGODB);
            assertEquals("27017", readText("#connection-port-field"));
            assertFalse(isNodeVisible("#connection-schema-field"));
            assertFalse(isNodeVisible("#connection-schema-label"));
            assertEquals("可留空", readPrompt("#connection-username-field"));
            assertEquals("可留空", readPrompt("#connection-password-field"));

            selectDbType(DbType.REDIS);
            assertEquals("6379", readText("#connection-port-field"));
            assertFalse(isNodeVisible("#connection-schema-field"));
            assertFalse(isNodeVisible("#connection-schema-label"));
            assertEquals("可留空", readPrompt("#connection-username-field"));
            assertEquals("可留空", readPrompt("#connection-password-field"));
        } finally {
            closeDialogIfNeeded(dialogRef.get());
            JavaFxRobotTestSupport.closeWindow(ownerStage);
        }
    }

    private Stage openOwnerStage() throws Exception {
        Stage stage = JavaFxRobotTestSupport.runOnFxThread(() -> {
            Stage currentStage = new Stage();
            currentStage.setScene(new Scene(new VBox(), 200, 120));
            currentStage.setAlwaysOnTop(true);
            currentStage.setX(80);
            currentStage.setY(60);
            currentStage.show();
            currentStage.toFront();
            currentStage.requestFocus();
            return currentStage;
        });
        assertNotNull(stage);
        JavaFxRobotTestSupport.waitForFxEvents();
        return stage;
    }

    private void closeDialogIfNeeded(ConnectionEditorDialog dialog) throws Exception {
        if (dialog != null && dialog.isShowing()) {
            JavaFxRobotTestSupport.runOnFxThread(() -> {
                dialog.close();
                return null;
            });
        }
    }

    private void setText(String selector, String value) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            TextInputControl input = (TextInputControl) findNode(selector);
            assertNotNull(input, "missing text input for selector " + selector);
            input.clear();
            input.appendText(value);
            return null;
        });
        JavaFxRobotTestSupport.waitForFxEvents();
    }

    @SuppressWarnings("unchecked")
    private void selectDbType(DbType dbType) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            ComboBox<DbType> comboBox = (ComboBox<DbType>) findNode("#connection-db-type-box");
            assertNotNull(comboBox, "missing db type combo box");
            comboBox.getSelectionModel().select(dbType);
            return null;
        });
        JavaFxRobotTestSupport.waitForFxEvents();
    }

    private String readText(String selector) throws Exception {
        return JavaFxRobotTestSupport.runOnFxThread(() -> {
            TextInputControl input = (TextInputControl) findNode(selector);
            assertNotNull(input, "missing text input for selector " + selector);
            return input.getText();
        });
    }

    private String readPrompt(String selector) throws Exception {
        return JavaFxRobotTestSupport.runOnFxThread(() -> {
            TextInputControl input = (TextInputControl) findNode(selector);
            assertNotNull(input, "missing text input for selector " + selector);
            return input.getPromptText();
        });
    }

    private String readLabelText(String selector) throws Exception {
        return JavaFxRobotTestSupport.runOnFxThread(() -> {
            Label label = (Label) findNode(selector);
            assertNotNull(label, "missing label for selector " + selector);
            return label.getText();
        });
    }

    private boolean isNodeVisible(String selector) throws Exception {
        return JavaFxRobotTestSupport.runOnFxThread(() -> {
            Node node = findNode(selector);
            assertNotNull(node, "missing node for selector " + selector);
            return node.isVisible() && node.isManaged();
        });
    }

    private void fireButton(String selector) throws Exception {
        JavaFxRobotTestSupport.runOnFxThread(() -> {
            ButtonBase button = (ButtonBase) findNode(selector);
            assertNotNull(button, "missing button for selector " + selector);
            button.fire();
            return null;
        });
        JavaFxRobotTestSupport.waitForFxEvents();
    }

    private Node findNode(String selector) {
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

    private void validateRequiredFields(ConnectionDraft draft) {
        if (draft.name() == null || draft.name().isBlank()) {
            throw new IllegalArgumentException("连接名称不能为空。");
        }
        if (draft.host() == null || draft.host().isBlank()) {
            throw new IllegalArgumentException("主机不能为空。");
        }
        if (draft.username() == null || draft.username().isBlank()) {
            throw new IllegalArgumentException("用户名不能为空。");
        }
        if (draft.password() == null || draft.password().isBlank()) {
            throw new IllegalArgumentException("新建连接时密码不能为空。");
        }
    }
}
