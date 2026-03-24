package cn.dbmcp.config;

import java.nio.file.Files;
import java.nio.file.Path;

public record AppPaths(Path userDataDir,
                       Path databaseFile,
                       Path keyFile,
                       Path applicationDir,
                       Path projectRoot,
                       String defaultMavenCommand) {
    private static final String APPLICATION_DIR_PROPERTY = "dbmcp.app.dir";
    private static final String JPACKAGE_APP_PATH_PROPERTY = "jpackage.app-path";
    private static final String USER_DATA_DIR_PROPERTY = "dbmcp.userDataDir";

    public static AppPaths create() {
        String configuredUserDataDir = System.getProperty(USER_DATA_DIR_PROPERTY);
        String configuredApplicationDir = System.getProperty(APPLICATION_DIR_PROPERTY);
        String jpackageAppPath = System.getProperty(JPACKAGE_APP_PATH_PROPERTY);
        Path userDataDir = configuredUserDataDir == null || configuredUserDataDir.isBlank()
                ? Path.of(System.getProperty("user.home")).resolve(".dbmcp")
                : Path.of(configuredUserDataDir).toAbsolutePath().normalize();
        Path databaseFile = userDataDir.resolve("dbmcp.sqlite");
        Path keyFile = userDataDir.resolve("master.key");
        Path applicationDir = resolveApplicationDir(jpackageAppPath, configuredApplicationDir);
        Path projectRoot = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        String defaultMavenCommand = Files.isRegularFile(Path.of("D:/apache-maven-3.9.14/bin/mvn.cmd"))
                ? "D:\\apache-maven-3.9.14\\bin\\mvn.cmd"
                : "mvn";
        return new AppPaths(userDataDir, databaseFile, keyFile, applicationDir, projectRoot, defaultMavenCommand);
    }

    private static Path resolveApplicationDir(String jpackageAppPath, String configuredApplicationDir) {
        if (jpackageAppPath != null && !jpackageAppPath.isBlank()) {
            Path launcherPath = Path.of(jpackageAppPath).toAbsolutePath().normalize();
            if (Files.isDirectory(launcherPath)) {
                return launcherPath;
            }
            Path parent = launcherPath.getParent();
            if (parent != null) {
                return parent;
            }
            return launcherPath;
        }
        if (configuredApplicationDir != null && !configuredApplicationDir.isBlank()) {
            return Path.of(configuredApplicationDir).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
    }
}
