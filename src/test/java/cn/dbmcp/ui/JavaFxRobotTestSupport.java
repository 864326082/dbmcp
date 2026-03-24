package cn.dbmcp.ui;

import cn.dbmcp.app.AppContext;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;
import javafx.stage.Window;
import javafx.stage.Stage;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class JavaFxRobotTestSupport {
    static final String USER_DATA_DIR_PROPERTY = "dbmcp.userDataDir";
    private static final AtomicBoolean TOOLKIT_STARTED = new AtomicBoolean();

    private JavaFxRobotTestSupport() {
    }

    static void ensureToolkitStarted() throws Exception {
        if (TOOLKIT_STARTED.compareAndSet(false, true)) {
            CountDownLatch latch = new CountDownLatch(1);
            try {
                Platform.startup(latch::countDown);
                assertTrue(latch.await(10, TimeUnit.SECONDS), "JavaFX toolkit did not start");
            } catch (IllegalStateException ex) {
                assertTrue(ex.getMessage() != null && ex.getMessage().contains("Toolkit already initialized"));
            }
        }
        Platform.setImplicitExit(false);
    }

    static StageHarness openMainWindow(AppContext context) throws Exception {
        Stage stage = runOnFxThread(() -> {
            Stage currentStage = new Stage();
            MainWindow mainWindow = new MainWindow(context, currentStage);
            Scene scene = new Scene(mainWindow.getRoot(), 1200, 800);
            currentStage.setScene(scene);
            currentStage.setAlwaysOnTop(true);
            currentStage.setX(120);
            currentStage.setY(80);
            currentStage.show();
            currentStage.toFront();
            currentStage.requestFocus();
            return currentStage;
        });
        Robot robot = runOnFxThread(Robot::new);
        waitForFxEvents();
        return new StageHarness(stage, robot);
    }

    static void closeWindow(Stage stage) throws Exception {
        if (!stage.isShowing()) {
            return;
        }
        runOnFxThread(() -> {
            if (stage.isShowing()) {
                stage.close();
            }
            return null;
        });
    }

    static void closeWindowContaining(String selector) throws Exception {
        runOnFxThread(() -> {
            for (Window window : Window.getWindows()) {
                if (window instanceof Stage stage && stage.isShowing() && stage.getScene() != null
                        && stage.getScene().lookup(selector) != null) {
                    stage.close();
                    break;
                }
            }
            return null;
        });
        waitForFxEvents();
    }

    static void clickAndType(Robot robot, Stage stage, String selector, String text) throws Exception {
        clickOn(robot, stage, selector);
        runOnFxThread(() -> {
            Node node = lookupNode(stage, selector);
            assertTrue(node instanceof TextInputControl, "node is not a text input for selector " + selector);
            TextInputControl textInput = (TextInputControl) node;
            textInput.clear();
            textInput.appendText(text);
            return null;
        });
        waitForFxEvents();
    }

    static void clickOn(Robot robot, Stage stage, String selector) throws Exception {
        clickOn(robot, stage, selector, 1);
    }

    static void doubleClickOn(Robot robot, Stage stage, String selector) throws Exception {
        clickOn(robot, stage, selector, 2);
    }

    static void clickOn(Robot robot, Stage stage, String selector, int clickCount) throws Exception {
        runOnFxThread(() -> {
            Node node = lookupNode(stage, selector);
            assertNotNull(node, "missing node for selector " + selector);
            Bounds bounds = node.localToScreen(node.getBoundsInLocal());
            assertNotNull(bounds, "missing screen bounds for selector " + selector);
            robot.mouseMove(bounds.getCenterX(), bounds.getCenterY());
            for (int i = 0; i < clickCount; i++) {
                robot.mouseClick(MouseButton.PRIMARY);
            }
            return null;
        });
        waitForFxEvents();
    }

    static void clickTabHeader(Robot robot, Stage stage, int index) throws Exception {
        runOnFxThread(() -> {
            Set<Node> headers = stage.getScene().getRoot().lookupAll(".tab");
            List<Node> ordered = headers.stream()
                    .filter(Node::isVisible)
                    .filter(node -> node.localToScreen(node.getBoundsInLocal()) != null)
                    .sorted(Comparator.comparingDouble(node -> node.localToScreen(node.getBoundsInLocal()).getMinX()))
                    .toList();
            assertTrue(ordered.size() > index, "missing visible tab header at index " + index);
            Bounds bounds = ordered.get(index).localToScreen(ordered.get(index).getBoundsInLocal());
            assertNotNull(bounds, "missing screen bounds for tab header " + index);
            robot.mouseMove(bounds.getCenterX(), bounds.getCenterY());
            robot.mouseClick(MouseButton.PRIMARY);
            return null;
        });
        waitForFxEvents();
    }

    static void waitForFxEvents() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS), "JavaFX event queue did not drain");
    }

    static void waitUntil(ThrowingBooleanSupplier condition, int timeoutSeconds, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        while (System.nanoTime() < deadline) {
            if (runOnFxThread(condition::getAsBoolean)) {
                return;
            }
            Thread.sleep(100);
        }
        assertTrue(runOnFxThread(condition::getAsBoolean), message);
    }

    static <T> T runOnFxThread(ThrowingSupplier<T> supplier) throws Exception {
        FutureTask<T> task = new FutureTask<>(supplier::get);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    private static Node lookupNode(Stage preferredStage, String selector) {
        if (preferredStage != null && preferredStage.getScene() != null) {
            Node node = preferredStage.getScene().lookup(selector);
            if (node != null) {
                return node;
            }
        }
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

    record StageHarness(Stage stage, Robot robot) {
    }

    @FunctionalInterface
    interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    @FunctionalInterface
    interface ThrowingBooleanSupplier {
        boolean getAsBoolean() throws Exception;
    }
}
