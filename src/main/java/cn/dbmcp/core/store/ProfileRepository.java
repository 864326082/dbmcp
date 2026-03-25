package cn.dbmcp.core.store;

import cn.dbmcp.config.AppSettings;
import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ConnectionDraft;
import cn.dbmcp.core.model.ConnectionProfile;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.McpWriteAudit;

import java.util.List;
import java.util.Optional;

public interface ProfileRepository {
    void initialize() throws Exception;

    List<ConnectionProfile> findProfiles() throws Exception;

    Optional<ConnectionProfile> findProfile(long id) throws Exception;

    ConnectionDraft loadDraft(long id) throws Exception;

    long saveConnection(ConnectionDraft draft) throws Exception;

    void deleteConnection(long id) throws Exception;

    List<MaskRule> findRules(long profileId) throws Exception;

    long saveRule(MaskRule rule) throws Exception;

    void deleteRule(long id) throws Exception;

    AppSettings loadAppSettings(String defaultMavenCommand) throws Exception;

    void saveAppSettings(AppSettings settings) throws Exception;

    SensitiveColumnSettings loadSensitiveColumnSettings() throws Exception;

    void saveSensitiveColumnSettings(SensitiveColumnSettings settings) throws Exception;

    boolean loadAutoSensitiveMaskEnabled(long profileId) throws Exception;

    void saveAutoSensitiveMaskEnabled(long profileId, boolean enabled) throws Exception;

    boolean loadMcpWriteEnabled(long profileId) throws Exception;

    void saveMcpWriteEnabled(long profileId, boolean enabled) throws Exception;

    long saveMcpWriteAudit(McpWriteAudit audit) throws Exception;
}
