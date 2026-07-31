package cn.dbmcp.app;

import cn.dbmcp.config.AppPaths;
import cn.dbmcp.config.AppSettings;
import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.adapter.DatabaseAdapterFactory;
import cn.dbmcp.core.service.ConnectionService;
import cn.dbmcp.core.service.CryptoService;
import cn.dbmcp.core.service.ExportService;
import cn.dbmcp.core.service.MetadataService;
import cn.dbmcp.core.service.QueryService;
import cn.dbmcp.core.service.WriteService;
import cn.dbmcp.core.store.ProfileRepository;
import cn.dbmcp.core.store.SQLiteProfileRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class AppContext implements AutoCloseable {
    private final AppPaths paths;
    private final CryptoService cryptoService;
    private final ProfileRepository repository;
    private final ConnectionService connectionService;
    private final MetadataService metadataService;
    private final QueryService queryService;
    private final ExportService exportService;
    private final WriteService writeService;
    private final ExecutorService executorService;
    private AppSettings settings;
    private SensitiveColumnSettings sensitiveColumnSettings;

    private AppContext(AppPaths paths,
                       CryptoService cryptoService,
                       ProfileRepository repository,
                       ConnectionService connectionService,
                       MetadataService metadataService,
                       QueryService queryService,
                       ExportService exportService,
                       WriteService writeService,
                       ExecutorService executorService,
                       AppSettings settings,
                       SensitiveColumnSettings sensitiveColumnSettings) {
        this.paths = paths;
        this.cryptoService = cryptoService;
        this.repository = repository;
        this.connectionService = connectionService;
        this.metadataService = metadataService;
        this.queryService = queryService;
        this.exportService = exportService;
        this.writeService = writeService;
        this.executorService = executorService;
        this.settings = settings;
        this.sensitiveColumnSettings = sensitiveColumnSettings;
    }

    public static AppContext create() throws Exception {
        AppPaths paths = AppPaths.create();
        Files.createDirectories(paths.userDataDir());

        CryptoService cryptoService = new CryptoService(paths.keyFile());
        ProfileRepository repository = new SQLiteProfileRepository(paths.databaseFile(), cryptoService);
        repository.initialize();

        AppSettings settings = repository.loadAppSettings(paths.defaultMavenCommand());
        SensitiveColumnSettings sensitiveColumnSettings = repository.loadSensitiveColumnSettings();
        DatabaseAdapterFactory adapterFactory = new DatabaseAdapterFactory();
        ConnectionService connectionService = new ConnectionService(adapterFactory, repository);
        MetadataService metadataService = new MetadataService(repository, connectionService);
        QueryService queryService = new QueryService(repository, connectionService);
        ExportService exportService = new ExportService(paths.applicationDir(), paths.projectRoot(), settings);
        WriteService writeService = new WriteService(repository, connectionService);
        ExecutorService executorService = Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "dbmcp-worker");
            thread.setDaemon(true);
            return thread;
        });
        return new AppContext(paths, cryptoService, repository, connectionService, metadataService, queryService, exportService, writeService, executorService, settings, sensitiveColumnSettings);
    }

    public AppPaths paths() {
        return paths;
    }

    public CryptoService cryptoService() {
        return cryptoService;
    }

    public ProfileRepository repository() {
        return repository;
    }

    public ConnectionService connectionService() {
        return connectionService;
    }

    public MetadataService metadataService() {
        return metadataService;
    }

    public QueryService queryService() {
        return queryService;
    }

    public ExportService exportService() {
        return exportService;
    }

    public WriteService writeService() {
        return writeService;
    }

    public ExecutorService executorService() {
        return executorService;
    }

    public AppSettings settings() {
        return settings;
    }

    public SensitiveColumnSettings sensitiveColumnSettings() {
        return sensitiveColumnSettings;
    }

    public void updateSettings(AppSettings settings) throws Exception {
        repository.saveAppSettings(settings);
        this.settings = settings;
        exportService.updateSettings(settings);
    }

    public void updateSensitiveColumnSettings(SensitiveColumnSettings sensitiveColumnSettings) throws Exception {
        this.sensitiveColumnSettings = sensitiveColumnSettings;
        repository.saveSensitiveColumnSettings(sensitiveColumnSettings);
    }

    @Override
    public void close() throws IOException {
        executorService.shutdownNow();
    }
}
