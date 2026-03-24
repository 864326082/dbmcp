package cn.dbmcp.ui;

import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.DbType;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class ConnectionEditorDialog {
    private final Dialog<ButtonType> dialog = new Dialog<>();
    private final ComboBox<DbType> dbTypeBox = new ComboBox<>();
    private final TextField nameField = new TextField();
    private final TextField hostField = new TextField();
    private final TextField portField = new TextField();
    private final TextField databaseField = new TextField();
    private final TextField schemaField = new TextField();
    private final TextField usernameField = new TextField();
    private final PasswordField passwordField = new PasswordField();
    private final TextField extraOptionsField = new TextField();
    private final CheckBox activeBox = new CheckBox("启用");
    private final Label databaseFieldLabel = new Label();
    private final Label schemaFieldLabel = new Label("Schema");
    private final Label usernameFieldLabel = new Label("用户名");
    private final Label passwordFieldLabel = new Label("密码");

    private final ButtonType testButtonType = new ButtonType("测试连接", ButtonBar.ButtonData.LEFT);
    private final ButtonType saveButtonType = new ButtonType("保存", ButtonBar.ButtonData.OK_DONE);
    private final ButtonType cancelButtonType = new ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE);
    private final Long editingId;

    private ButtonBase testButton;
    private ButtonBase saveButton;
    private ButtonBase cancelButton;
    private boolean busy;
    private boolean applyingDbTypeSpec;
    private boolean schemaValueManagedByDialog;

    ConnectionEditorDialog(Stage stage, ConnectionDraft existingDraft, ConnectionProfile profile) {
        this.editingId = profile == null ? null : profile.id();
        dialog.initOwner(Objects.requireNonNull(stage, "stage"));
        dialog.setTitle(profile == null ? "新建连接" : "编辑连接");
        dialog.setHeaderText(profile == null ? "新建连接" : "编辑连接");
        dialog.getDialogPane().setId("connection-editor-dialog-pane");
        dialog.getDialogPane().getButtonTypes().setAll(testButtonType, saveButtonType, cancelButtonType);
        dialog.getDialogPane().setContent(buildForm(existingDraft));
        configureButtons();
        dialog.setOnCloseRequest(event -> {
            if (busy) {
                event.consume();
            }
        });
    }

    void show() {
        dialog.show();
    }

    void close() {
        dialog.close();
    }

    boolean isShowing() {
        Window ownerWindow = ownerWindow();
        return ownerWindow != null && ownerWindow.isShowing();
    }

    Window ownerWindow() {
        return dialog.getDialogPane().getScene() == null ? null : dialog.getDialogPane().getScene().getWindow();
    }

    void setBusy(boolean busy) {
        this.busy = busy;
        if (testButton != null) {
            testButton.setDisable(busy);
        }
        if (saveButton != null) {
            saveButton.setDisable(busy);
        }
        if (cancelButton != null) {
            cancelButton.setDisable(busy);
        }
    }

    void bindTestAction(ThrowingConsumer<ConnectionDraft> validator,
                        Consumer<ConnectionDraft> action,
                        BiConsumer<String, String> warningHandler) {
        installDraftActionFilter(testButton, validator, action, warningHandler);
    }

    void bindSaveAction(ThrowingConsumer<ConnectionDraft> validator,
                        Consumer<ConnectionDraft> action,
                        BiConsumer<String, String> warningHandler) {
        installDraftActionFilter(saveButton, validator, action, warningHandler);
    }

    ConnectionDraft readDraft() {
        DbType type = dbTypeBox.getValue() == null ? DbType.SQL_SERVER : dbTypeBox.getValue();
        return new ConnectionDraft(
                editingId,
                trimmed(nameField.getText()),
                type,
                trimmed(hostField.getText()),
                parsePort(portField.getText(), type.defaultPort()),
                trimmed(databaseField.getText()),
                type.schemaFieldVisible() ? trimmed(schemaField.getText()) : null,
                trimmed(usernameField.getText()),
                passwordField.getText(),
                trimmed(extraOptionsField.getText()),
                activeBox.isSelected()
        );
    }

    private GridPane buildForm(ConnectionDraft existingDraft) {
        dbTypeBox.setId("connection-db-type-box");
        nameField.setId("connection-name-field");
        hostField.setId("connection-host-field");
        portField.setId("connection-port-field");
        databaseField.setId("connection-database-field");
        schemaField.setId("connection-schema-field");
        usernameField.setId("connection-username-field");
        passwordField.setId("connection-password-field");
        extraOptionsField.setId("connection-extra-options-field");
        activeBox.setId("connection-active-box");
        databaseFieldLabel.setId("connection-database-label");
        schemaFieldLabel.setId("connection-schema-label");

        dbTypeBox.getItems().setAll(DbType.values());
        DbType initialType = existingDraft == null ? DbType.SQL_SERVER : existingDraft.dbType();
        dbTypeBox.setValue(initialType);

        nameField.setText(existingDraft == null ? "" : blank(existingDraft.name()));
        hostField.setText(existingDraft == null ? "127.0.0.1" : blank(existingDraft.host()));
        portField.setText(existingDraft == null ? String.valueOf(initialType.defaultPort()) : String.valueOf(existingDraft.port()));
        databaseField.setText(existingDraft == null ? "" : blank(existingDraft.databaseName()));
        schemaField.setText(existingDraft == null ? "" : blank(existingDraft.schemaName()));
        usernameField.setText(existingDraft == null ? "" : blank(existingDraft.username()));
        passwordField.setText(existingDraft == null ? "" : blank(existingDraft.password()));
        extraOptionsField.setText(existingDraft == null ? "" : blank(existingDraft.extraOptions()));
        activeBox.setSelected(existingDraft == null || existingDraft.active());
        schemaValueManagedByDialog = false;

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(12);
        form.setPadding(new Insets(16));
        addRow(form, 0, new Label("名称"), nameField);
        addRow(form, 1, new Label("数据库类型"), dbTypeBox);
        addRow(form, 2, new Label("主机"), hostField);
        addRow(form, 3, new Label("端口"), portField);
        addRow(form, 4, databaseFieldLabel, databaseField);
        addRow(form, 5, schemaFieldLabel, schemaField);
        addRow(form, 6, usernameFieldLabel, usernameField);
        addRow(form, 7, passwordFieldLabel, passwordField);
        addRow(form, 8, new Label("附加参数"), extraOptionsField);
        form.add(activeBox, 1, 9);

        applyDbTypeFormSpec(null, initialType, false);

        schemaField.textProperty().addListener((obs, oldValue, newValue) -> {
            if (!applyingDbTypeSpec) {
                schemaValueManagedByDialog = false;
            }
        });
        dbTypeBox.valueProperty().addListener((obs, previousType, selectedType) -> {
            if (selectedType != null) {
                applyDbTypeFormSpec(previousType, selectedType, true);
            }
        });
        return form;
    }

    private void configureButtons() {
        testButton = setButtonId(testButtonType, "test-connection-button");
        saveButton = setButtonId(saveButtonType, "save-connection-button");
        cancelButton = setButtonId(cancelButtonType, "cancel-connection-button");
    }

    private ButtonBase setButtonId(ButtonType buttonType, String id) {
        Node button = dialog.getDialogPane().lookupButton(buttonType);
        if (button instanceof ButtonBase buttonBase) {
            buttonBase.setId(id);
            return buttonBase;
        }
        return null;
    }

    private void installDraftActionFilter(ButtonBase button,
                                          ThrowingConsumer<ConnectionDraft> validator,
                                          Consumer<ConnectionDraft> action,
                                          BiConsumer<String, String> warningHandler) {
        if (button == null) {
            return;
        }
        button.addEventFilter(ActionEvent.ACTION, event -> {
            event.consume();
            if (busy) {
                return;
            }
            try {
                ConnectionDraft draft = readDraft();
                validator.accept(draft);
                action.accept(draft);
            } catch (Exception ex) {
                warningHandler.accept("连接信息不完整", messageFrom(ex));
            }
        });
    }

    private void applyDbTypeFormSpec(DbType previousType, DbType selectedType, boolean applySmartDefaults) {
        databaseFieldLabel.setText(selectedType.databaseFieldLabel());
        portField.setPromptText(String.valueOf(selectedType.defaultPort()));
        databaseField.setPromptText(databasePromptFor(selectedType));
        schemaField.setPromptText(selectedType.schemaFieldPrompt());
        extraOptionsField.setPromptText(selectedType.extraOptionsPrompt());
        usernameField.setPromptText(selectedType.usernameRequired() ? "" : "可留空");
        passwordField.setPromptText(editingId == null
                ? (selectedType.passwordRequiredOnCreate() ? "必填" : "可留空")
                : "留空表示保留原密码");
        setNodeVisibility(schemaFieldLabel, selectedType.schemaFieldVisible());
        setNodeVisibility(schemaField, selectedType.schemaFieldVisible());
        if (!applySmartDefaults) {
            return;
        }
        applyDefaultPort(previousType, selectedType);
        applySchemaSuggestion(selectedType);
    }

    private String databasePromptFor(DbType selectedType) {
        if (selectedType == DbType.SQL_SERVER) {
            return "\u53ef\u7559\u7a7a\uff1b\u7559\u7a7a\u65f6\u5148\u6d4f\u89c8\u5f53\u524d\u8d26\u53f7\u53ef\u8bbf\u95ee\u7684\u6570\u636e\u5e93\uff0c\u586b\u5199\u540e\u56fa\u5b9a\u6d4f\u89c8\u8be5\u6570\u636e\u5e93";
        }
        return selectedType.databaseFieldPrompt();
    }

    private void applyDefaultPort(DbType previousType, DbType selectedType) {
        String currentPort = trimmed(portField.getText());
        if (currentPort == null) {
            portField.setText(String.valueOf(selectedType.defaultPort()));
            return;
        }
        if (previousType == null) {
            return;
        }
        try {
            if (Integer.parseInt(currentPort) == previousType.defaultPort()) {
                portField.setText(String.valueOf(selectedType.defaultPort()));
            }
        } catch (NumberFormatException ignored) {
            // Keep the user's in-progress custom input and let regular validation report it later.
        }
    }

    private void applySchemaSuggestion(DbType selectedType) {
        if (!selectedType.schemaFieldVisible()) {
            schemaValueManagedByDialog = false;
            return;
        }
        String currentSchema = trimmed(schemaField.getText());
        if (!schemaValueManagedByDialog && currentSchema != null) {
            return;
        }
        String nextSchema = blank(selectedType.schemaSuggestedValue());
        applyingDbTypeSpec = true;
        try {
            schemaField.setText(nextSchema);
        } finally {
            applyingDbTypeSpec = false;
        }
        schemaValueManagedByDialog = !nextSchema.isBlank();
    }

    private void addRow(GridPane gridPane, int row, Label label, Node field) {
        gridPane.add(label, 0, row);
        gridPane.add(field, 1, row);
        GridPane.setHgrow(field, Priority.ALWAYS);
        if (field instanceof TextField textField) {
            textField.setPrefWidth(320);
        }
        if (field instanceof ComboBox<?> comboBox) {
            comboBox.setPrefWidth(320);
        }
        if (field instanceof TextArea textArea) {
            textArea.setPrefRowCount(4);
        }
    }

    private void setNodeVisibility(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private String blank(String value) {
        return value == null ? "" : value;
    }

    private String trimmed(String value) {
        if (value == null) {
            return null;
        }
        String result = value.trim();
        return result.isEmpty() ? null : result;
    }

    private String messageFrom(Exception ex) {
        return ex.getMessage() == null || ex.getMessage().isBlank()
                ? ex.getClass().getSimpleName()
                : ex.getMessage();
    }

    private int parsePort(String text, int defaultPort) {
        if (text == null || text.isBlank()) {
            return defaultPort;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("端口必须是数字。");
        }
    }

    @FunctionalInterface
    interface ThrowingConsumer<T> {
        void accept(T value) throws Exception;
    }
}
