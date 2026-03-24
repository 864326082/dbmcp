package cn.dbmcp.app;

import javafx.geometry.Dimension2D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DbmcpApplicationTest {
    @Test
    void initialSceneSizeUsesScaledVisualBoundsOnSmallerScreens() {
        Dimension2D size = DbmcpApplication.calculateInitialSceneSize(1366, 768);

        assertEquals(1229.4, size.getWidth(), 0.0001);
        assertEquals(691.2, size.getHeight(), 0.0001);
        assertTrue(size.getWidth() <= 1366);
        assertTrue(size.getHeight() <= 768);
    }

    @Test
    void initialSceneSizeCapsWidthButKeepsScaledHeightOnFullHdScreens() {
        Dimension2D size = DbmcpApplication.calculateInitialSceneSize(1920, 1080);

        assertEquals(1600, size.getWidth(), 0.0001);
        assertEquals(972, size.getHeight(), 0.0001);
        assertTrue(size.getWidth() <= 1920);
        assertTrue(size.getHeight() <= 1080);
    }

    @Test
    void initialSceneSizeCapsBothDimensionsOnLargeScreens() {
        Dimension2D size = DbmcpApplication.calculateInitialSceneSize(2560, 1440);

        assertEquals(1600, size.getWidth(), 0.0001);
        assertEquals(980, size.getHeight(), 0.0001);
        assertTrue(size.getWidth() <= 2560);
        assertTrue(size.getHeight() <= 1440);
    }
}
