package cn.dbmcp.ui;

import cn.dbmcp.app.AppContext;
import javafx.scene.Parent;
import javafx.stage.Stage;

import java.util.Objects;

public final class MainWindow {
    private final NavicatWorkspaceWindow workspaceWindow;

    public MainWindow(AppContext context, Stage stage) {
        this.workspaceWindow = new NavicatWorkspaceWindow(
                Objects.requireNonNull(context, "context"),
                Objects.requireNonNull(stage, "stage")
        );
    }

    public Parent getRoot() {
        return workspaceWindow.getRoot();
    }
}
