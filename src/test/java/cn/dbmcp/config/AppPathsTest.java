package cn.dbmcp.config;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppPathsTest {
    @Test
    void usesConfiguredApplicationDirectoryWhenProvided() {
        String originalJpackageAppPath = System.getProperty("jpackage.app-path");
        String originalApplicationDir = System.getProperty("dbmcp.app.dir");
        String originalUserDataDir = System.getProperty("dbmcp.userDataDir");
        try {
            System.setProperty("dbmcp.app.dir", "D:/dbmcp-installed/app");
            System.setProperty("dbmcp.userDataDir", "D:/dbmcp-installed/data");

            AppPaths paths = AppPaths.create();

            assertEquals(Path.of("D:/dbmcp-installed/app").toAbsolutePath().normalize(), paths.applicationDir());
            assertEquals(Path.of("D:/dbmcp-installed/data").toAbsolutePath().normalize(), paths.userDataDir());
        } finally {
            restoreProperty("jpackage.app-path", originalJpackageAppPath);
            restoreProperty("dbmcp.app.dir", originalApplicationDir);
            restoreProperty("dbmcp.userDataDir", originalUserDataDir);
        }
    }

    @Test
    void prefersInstalledLauncherDirectoryWhenJpackageAppPathIsPresent() {
        String originalJpackageAppPath = System.getProperty("jpackage.app-path");
        String originalApplicationDir = System.getProperty("dbmcp.app.dir");
        try {
            System.setProperty("jpackage.app-path", "D:/dbmcp/dbmcp.exe");
            System.setProperty("dbmcp.app.dir", "D:/wrong-fallback");

            AppPaths paths = AppPaths.create();

            assertEquals(Path.of("D:/dbmcp").toAbsolutePath().normalize(), paths.applicationDir());
        } finally {
            restoreProperty("jpackage.app-path", originalJpackageAppPath);
            restoreProperty("dbmcp.app.dir", originalApplicationDir);
        }
    }

    private void restoreProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
            return;
        }
        System.setProperty(name, value);
    }
}
