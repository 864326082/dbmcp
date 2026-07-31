package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.ColumnMetadata;
import cn.dbmcp.core.model.MaskMode;
import cn.dbmcp.core.model.MaskRule;
import cn.dbmcp.core.model.MaskScopeType;
import cn.dbmcp.core.model.MaskTemplate;
import cn.dbmcp.core.model.PreviewData;
import cn.dbmcp.core.model.QueryColumn;
import cn.dbmcp.core.model.QueryResult;
import cn.dbmcp.core.model.RuleOrigin;
import cn.dbmcp.core.model.SensitiveType;
import cn.dbmcp.core.model.TableMaskColumnState;
import cn.dbmcp.core.model.TableMaskOverview;
import com.fasterxml.jackson.databind.ObjectMapper;
import oracle.sql.TIMESTAMP;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskingServiceTest {
    private final MaskingService maskingService = new MaskingService();
    private final MaskRuleResolver resolver = new MaskRuleResolver();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void queryMaskingUsesSourceColumnForAliasesAndHidesUntraceableExpressions() {
        QueryResult raw = new QueryResult(
                List.of(
                        new QueryColumn("mobile", "VARCHAR", "crm", "dbo", "users", "phone", true, false, null),
                        new QueryColumn("email_alias", "VARCHAR", "crm", "dbo", "users", "email", true, false, null),
                        new QueryColumn("computed", "VARCHAR", "", "", "", "", false, false, null)
                ),
                List.of(Map.of(
                        "mobile", "13800006124",
                        "email_alias", "8573217@example.com",
                        "computed", "phone=13800006124"
                )),
                false,
                "",
                4L,
                64L
        );

        QueryResult masked = maskingService.applyQueryMasking(
                raw,
                List.of(),
                "crm",
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of("mobile", "email_alias", "computed"), masked.columns().stream().map(QueryColumn::label).toList());
        assertEquals("138****6124", masked.rows().getFirst().get("mobile"));
        assertEquals("85****7@e******.com", masked.rows().getFirst().get("email_alias"));
        assertEquals(MaskingService.UNTRACEABLE_QUERY_VALUE, masked.rows().getFirst().get("computed"));
        assertTrue(masked.columns().get(0).masked());
        assertTrue(masked.columns().get(2).masked());
    }

    @Test
    void queryMaskingKeepsManualRulePriorityAndDropsDeniedSourceColumn() {
        QueryResult raw = new QueryResult(
                List.of(
                        new QueryColumn("phone", "VARCHAR", "crm", "dbo", "users", "phone", true, false, null),
                        new QueryColumn("note", "VARCHAR", "crm", "dbo", "users", "note", true, false, null)
                ),
                List.of(Map.of("phone", "13800006124", "note", "keep")),
                false,
                "",
                1L,
                20L
        );

        QueryResult masked = maskingService.applyQueryMasking(
                raw,
                List.of(
                        new MaskRule(1L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.MASK_FIXED, "manual", null, null),
                        new MaskRule(2L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "note", false, MaskMode.DENY, null, null, null)
                ),
                "crm",
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of("phone"), masked.columns().stream().map(QueryColumn::label).toList());
        assertEquals("manual", masked.rows().getFirst().get("phone"));
    }

    @Test
    void maskingDefaultsToVisibleWhenNoRuleMatches() {
        PreviewData preview = maskingService.apply(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(),
                "crm",
                "dbo",
                "users"
        );

        assertEquals(List.of("phone", "email", "note"), preview.columns());
        assertEquals(1, preview.rows().size());
        assertEquals("13800006124", preview.rows().getFirst().get("phone"));
        assertEquals("8573217@example.com", preview.rows().getFirst().get("email"));
        assertEquals("keep-me", preview.rows().getFirst().get("note"));
        assertEquals(0, preview.autoSensitiveColumnCount());
    }

    @Test
    void maskingKeepsManualMasksWhileLeavingOtherColumnsVisible() {
        PreviewData preview = maskingService.apply(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(
                        new MaskRule(1L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.MASK_FIXED, "***", null, null),
                        new MaskRule(2L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "email", true, MaskMode.MASK_HASH, null, null, null)
                ),
                "crm",
                "dbo",
                "users"
        );

        assertEquals(List.of("phone", "email", "note"), preview.columns());
        assertEquals("***", preview.rows().getFirst().get("phone"));
        assertEquals(sha256("8573217@example.com"), preview.rows().getFirst().get("email"));
        assertEquals("keep-me", preview.rows().getFirst().get("note"));
        assertEquals(0, preview.autoSensitiveColumnCount());
    }

    @Test
    void resolverPrefersMostSpecificRuleAndLatestIdOnTie() {
        MaskRule resolved = resolver.resolve(
                        List.of(
                                new MaskRule(1L, 1L, MaskScopeType.TABLE, "crm", "dbo", "users", null, true, MaskMode.MASK_ALL, null, null, null),
                                new MaskRule(2L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.MASK_FIXED, "first", null, null),
                                new MaskRule(3L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.MASK_FIXED, "second", null, null)
                        ),
                        "crm",
                        "dbo",
                        "users",
                        "phone"
                )
                .orElseThrow();

        assertEquals(3L, resolved.id());
        assertEquals("second", resolved.replacement());
    }

    @Test
    void resolverApplyMaskCoversAllowDenyHashAndTemplateModes() {
        assertEquals("value", resolver.applyMask(new MaskRule(1L, 1L, MaskScopeType.COLUMN, null, null, null, "col", true, MaskMode.ALLOW, null, null, null), "value"));
        assertNull(resolver.applyMask(new MaskRule(2L, 1L, MaskScopeType.COLUMN, null, null, null, "col", true, MaskMode.DENY, null, null, null), "value"));
        assertEquals("fixed", resolver.applyMask(new MaskRule(3L, 1L, MaskScopeType.COLUMN, null, null, null, "col", true, MaskMode.MASK_FIXED, "fixed", null, null), "value"));
        assertEquals(sha256("value"), resolver.applyMask(new MaskRule(4L, 1L, MaskScopeType.COLUMN, null, null, null, "col", true, MaskMode.MASK_HASH, null, null, null), "value"));
        assertEquals("139****6124", resolver.applyMask(new MaskRule(5L, 1L, MaskScopeType.COLUMN, null, null, null, "phone", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.PHONE_CN, null), "13912346124"));
        assertEquals("85****7@e******.com", resolver.applyMask(new MaskRule(6L, 1L, MaskScopeType.COLUMN, null, null, null, "email", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.EMAIL_BASIC, null), "8573217@example.com"));
        assertEquals("110105********1234", resolver.applyMask(new MaskRule(7L, 1L, MaskScopeType.COLUMN, null, null, null, "idcard", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.ID_CARD_CN, null), "110105199001011234"));
        assertEquals("12**56", resolver.applyMask(new MaskRule(8L, 1L, MaskScopeType.COLUMN, null, null, null, "qq", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.QQ_BASIC, null), "123456"));
        assertEquals("Shenzh**", resolver.applyMask(new MaskRule(9L, 1L, MaskScopeType.COLUMN, null, null, null, "addr", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.ADDRESS_BASIC, null), "Shenzhen"));
        assertEquals("T*m", resolver.applyMask(new MaskRule(10L, 1L, MaskScopeType.COLUMN, null, null, null, "name", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.NAME_EDGE, null), "Tom"));
        assertEquals("A***e", resolver.applyMask(new MaskRule(11L, 1L, MaskScopeType.COLUMN, null, null, null, "name", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.NAME_EDGE, null), "Alice"));
        assertEquals("\u738b*", resolver.applyMask(new MaskRule(12L, 1L, MaskScopeType.COLUMN, null, null, null, "name", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.NAME_EDGE, null), "\u738b\u4e94"));
        assertEquals("zgh******18", resolver.applyMask(new MaskRule(13L, 1L, MaskScopeType.COLUMN, null, null, null, "account", true, MaskMode.MASK_TEMPLATE, null, MaskTemplate.ACCOUNT_EDGE, null), "zgh20260018"));
    }

    @Test
    void buildTableMaskOverviewExposesManualAutoAndDefaultStates() {
        TableMaskOverview overview = maskingService.buildTableMaskOverview(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(new MaskRule(1L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", true, MaskMode.ALLOW, null, null, null)),
                "crm",
                "dbo",
                "users",
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                true
        );

        assertEquals(List.of("phone", "email", "note"), overview.previewData().columns());
        assertEquals("13800006124", overview.previewData().rows().getFirst().get("phone"));
        assertEquals("85****7@e******.com", overview.previewData().rows().getFirst().get("email"));
        assertEquals("keep-me", overview.previewData().rows().getFirst().get("note"));
        assertEquals(1, overview.previewData().autoSensitiveColumnCount());

        TableMaskColumnState phone = overview.columns().get(0);
        TableMaskColumnState email = overview.columns().get(1);
        TableMaskColumnState note = overview.columns().get(2);

        assertEquals(RuleOrigin.MANUAL, phone.ruleOrigin());
        assertEquals(MaskMode.ALLOW, phone.maskMode());
        assertNull(phone.matchedKeyword());
        assertEquals(phone.manualRule(), phone.effectiveRule());
        assertEquals("13800006124", phone.previewValue());

        assertEquals(RuleOrigin.AUTO, email.ruleOrigin());
        assertEquals(MaskMode.MASK_TEMPLATE, email.maskMode());
        assertEquals(SensitiveType.EMAIL, email.sensitiveType());
        assertEquals(MaskTemplate.EMAIL_BASIC, email.maskTemplate());
        assertEquals("email", email.matchedKeyword());
        assertNull(email.matchedScopeRule());
        assertNull(email.manualRule());
        assertEquals("85****7@e******.com", email.previewValue());

        assertEquals(RuleOrigin.DEFAULT_ALLOW, note.ruleOrigin());
        assertEquals(MaskMode.ALLOW, note.maskMode());
        assertNull(note.manualRule());
        assertEquals(MaskMode.ALLOW, note.effectiveRule().maskMode());
        assertEquals("keep-me", note.previewValue());
    }

    @Test
    void defaultScopedNameMaskingAppliesWithinBusinessTableScope() {
        List<ColumnMetadata> columns = List.of(
                new ColumnMetadata("dbo", "BIZ_USER", "name", "VARCHAR", 50, true, null),
                new ColumnMetadata("dbo", "BIZ_USER", "login_password", "VARCHAR", 50, true, null),
                new ColumnMetadata("dbo", "BIZ_USER", "employee_no", "VARCHAR", 50, true, null),
                new ColumnMetadata("dbo", "BIZ_USER", "note", "VARCHAR", 200, true, null)
        );
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", "Tom");
        row.put("login_password", "already-hashed-value");
        row.put("employee_no", "zgh20260018");
        row.put("note", "keep-me");

        TableMaskOverview overview = maskingService.buildTableMaskOverview(
                columns,
                List.of(row),
                List.of(),
                "crm",
                "dbo",
                "BIZ_USER",
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of("name", "login_password", "employee_no", "note"), overview.previewData().columns());
        assertEquals("T*m", overview.previewData().rows().getFirst().get("name"));
        assertEquals("******", overview.previewData().rows().getFirst().get("login_password"));
        assertEquals("zgh******18", overview.previewData().rows().getFirst().get("employee_no"));
        assertEquals("keep-me", overview.previewData().rows().getFirst().get("note"));
        assertEquals(3, overview.previewData().autoSensitiveColumnCount());

        TableMaskColumnState nameState = overview.columns().get(0);
        TableMaskColumnState passwordState = overview.columns().get(1);
        TableMaskColumnState accountState = overview.columns().get(2);

        assertEquals(RuleOrigin.AUTO, nameState.ruleOrigin());
        assertEquals(SensitiveType.NAME, nameState.sensitiveType());
        assertEquals(MaskTemplate.NAME_EDGE, nameState.maskTemplate());
        assertEquals("table=BIZ_*;column=name", nameState.matchedScopeRule());
        assertEquals("T*m", nameState.previewValue());

        assertEquals(RuleOrigin.AUTO, passwordState.ruleOrigin());
        assertEquals(SensitiveType.PASSWORD, passwordState.sensitiveType());
        assertEquals(MaskMode.MASK_FIXED, passwordState.maskMode());
        assertEquals("******", passwordState.replacement());
        assertNull(passwordState.matchedScopeRule());
        assertNull(passwordState.maskTemplate());
        assertEquals("******", passwordState.previewValue());

        assertEquals(RuleOrigin.AUTO, accountState.ruleOrigin());
        assertEquals(SensitiveType.ACCOUNT_ID, accountState.sensitiveType());
        assertEquals(MaskTemplate.ACCOUNT_EDGE, accountState.maskTemplate());
        assertNull(accountState.matchedScopeRule());
        assertEquals("zgh******18", accountState.previewValue());
    }

    @Test
    void defaultScopedNameMaskingDoesNotApplyOutsideConfiguredScope() {
        List<ColumnMetadata> columns = List.of(
                new ColumnMetadata("dbo", "users", "full_name", "VARCHAR", 50, true, null),
                new ColumnMetadata("dbo", "users", "note", "VARCHAR", 200, true, null)
        );
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("full_name", "Tom");
        row.put("note", "keep-me");

        TableMaskOverview overview = maskingService.buildTableMaskOverview(
                columns,
                List.of(row),
                List.of(),
                "crm",
                "dbo",
                "users",
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of("full_name", "note"), overview.previewData().columns());
        assertEquals("Tom", overview.previewData().rows().getFirst().get("full_name"));
        assertEquals("keep-me", overview.previewData().rows().getFirst().get("note"));
        assertEquals(0, overview.previewData().autoSensitiveColumnCount());

        TableMaskColumnState fullNameState = overview.columns().getFirst();
        assertEquals(RuleOrigin.DEFAULT_ALLOW, fullNameState.ruleOrigin());
        assertNull(fullNameState.sensitiveType());
        assertNull(fullNameState.matchedKeyword());
        assertNull(fullNameState.matchedScopeRule());
        assertEquals("Tom", fullNameState.previewValue());
    }

    @Test
    void manualRulesOverrideAutoSensitiveMasking() {
        PreviewData preview = maskingService.apply(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(
                        new MaskRule(1L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "email", true, MaskMode.MASK_FIXED, "manual-email", null, null),
                        new MaskRule(2L, 1L, MaskScopeType.COLUMN, "crm", "dbo", "users", "phone", false, MaskMode.DENY, null, null, null)
                ),
                "crm",
                "dbo",
                "users",
                SensitiveColumnSettings.defaults(),
                true
        );

        assertEquals(List.of("email", "note"), preview.columns());
        assertEquals("manual-email", preview.rows().getFirst().get("email"));
        assertEquals("keep-me", preview.rows().getFirst().get("note"));
        assertEquals(0, preview.autoSensitiveColumnCount());
    }

    @Test
    void autoSensitiveMaskDoesNotApplyWhenDisabledButDefaultAllowRemains() {
        PreviewData preview = maskingService.apply(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(),
                "crm",
                "dbo",
                "users",
                SensitiveColumnSettings.defaults(),
                false
        );

        assertEquals(List.of("phone", "email", "note"), preview.columns());
        assertEquals("13800006124", preview.rows().getFirst().get("phone"));
        assertEquals("8573217@example.com", preview.rows().getFirst().get("email"));
        assertEquals("keep-me", preview.rows().getFirst().get("note"));
        assertEquals(0, preview.autoSensitiveColumnCount());
    }

    @Test
    void autoSensitiveEmailPreviewRemainsMaskedAfterJsonSerialization() throws Exception {
        PreviewData preview = maskingService.apply(
                sampleColumns(),
                List.of(sampleRow()),
                List.of(),
                "crm",
                "dbo",
                "users",
                settings(Map.of(SensitiveType.EMAIL, List.of("email"))),
                true
        );

        assertEquals("85****7@e******.com", preview.rows().getFirst().get("email"));
        assertEquals(
                "85****7@e******.com",
                objectMapper.readTree(objectMapper.writeValueAsString(preview.rows())).get(0).path("email").asText()
        );
    }

    @Test
    void previewValuesAreNormalizedToSerializableScalarsForDriverSpecificObjects() throws Exception {
        TIMESTAMP oracleTimestamp = new TIMESTAMP(Timestamp.valueOf("2026-03-21 15:25:09"));
        PreviewData preview = maskingService.apply(
                List.of(new ColumnMetadata("SYS", "AUDIT_LOG", "created_at", "TIMESTAMP", 0, true, null)),
                List.of(Map.of("created_at", oracleTimestamp)),
                List.of(),
                "FREEPDB1",
                "SYS",
                "AUDIT_LOG"
        );

        assertEquals(List.of("created_at"), preview.columns());
        assertEquals(oracleTimestamp.toString(), preview.rows().getFirst().get("created_at"));
        assertEquals(oracleTimestamp.toString(), objectMapper.readTree(objectMapper.writeValueAsString(preview.rows())).get(0).path("created_at").asText());
    }

    @Test
    void previewClobValuesAreMaterializedToText() throws Exception {
        javax.sql.rowset.serial.SerialClob clob = new javax.sql.rowset.serial.SerialClob("oracle.sql clob payload".toCharArray());
        PreviewData preview = maskingService.apply(
                List.of(new ColumnMetadata("SYS", "SYS_USER", "authority", "CLOB", 0, true, null)),
                List.of(Map.of("authority", clob)),
                List.of(),
                "FREEPDB1",
                "SYS",
                "SYS_USER"
        );

        assertEquals(List.of("authority"), preview.columns());
        assertEquals("oracle.sql clob payload", preview.rows().getFirst().get("authority"));
        assertEquals("oracle.sql clob payload", objectMapper.readTree(objectMapper.writeValueAsString(preview.rows())).get(0).path("authority").asText());
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType) {
        EnumMap<SensitiveType, String> groupedText = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            groupedText.put(type, String.join("\n", keywordsByType.getOrDefault(type, List.of())));
        }
        return SensitiveColumnSettings.fromGroupedText(groupedText, "");
    }

    private List<ColumnMetadata> sampleColumns() {
        return List.of(
                new ColumnMetadata("dbo", "users", "phone", "VARCHAR", 20, true, null),
                new ColumnMetadata("dbo", "users", "email", "VARCHAR", 100, true, null),
                new ColumnMetadata("dbo", "users", "note", "VARCHAR", 200, true, null)
        );
    }

    private Map<String, Object> sampleRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("phone", "13800006124");
        row.put("email", "8573217@example.com");
        row.put("note", "keep-me");
        return row;
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte current : bytes) {
                builder.append(String.format("%02x", current));
            }
            return builder.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
