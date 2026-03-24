package cn.dbmcp.app;

import cn.dbmcp.ui.MainWindow;
import javafx.application.Application;
import javafx.geometry.Dimension2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

public final class DbmcpApplication extends Application {
    static final double TARGET_SCENE_WIDTH = 1600;
    static final double TARGET_SCENE_HEIGHT = 980;
    static final double VISUAL_BOUNDS_SCALE = 0.9;

    private AppContext context;

    @Override
    public void start(Stage stage) throws Exception {
        context = AppContext.create();
        MainWindow mainWindow = new MainWindow(context, stage);
        Dimension2D initialSceneSize = calculateInitialSceneSize(Screen.getPrimary().getVisualBounds());

        Scene scene = new Scene(mainWindow.getRoot(), initialSceneSize.getWidth(), initialSceneSize.getHeight());
        scene.getStylesheets().add(getClass().getResource("/cn/dbmcp/ui/app.css").toExternalForm());

        stage.setTitle("dbmcp - 数据库脱敏与 MCP 配置中心");
        stage.setMaximized(false);
        stage.setFullScreen(false);
        stage.setResizable(true);
        stage.setScene(scene);
        stage.show();
        stage.centerOnScreen();
    }

    @Override
    public void stop() throws Exception {
        if (context != null) {
            context.close();
        }
    }

    static Dimension2D calculateInitialSceneSize(Rectangle2D visualBounds) {
        return calculateInitialSceneSize(visualBounds.getWidth(), visualBounds.getHeight());
    }

    static Dimension2D calculateInitialSceneSize(double visualWidth, double visualHeight) {
        double width = Math.min(TARGET_SCENE_WIDTH, visualWidth * VISUAL_BOUNDS_SCALE);
        double height = Math.min(TARGET_SCENE_HEIGHT, visualHeight * VISUAL_BOUNDS_SCALE);
        return new Dimension2D(width, height);
    }
}
