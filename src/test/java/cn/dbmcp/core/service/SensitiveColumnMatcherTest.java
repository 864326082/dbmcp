package cn.dbmcp.core.service;

import cn.dbmcp.config.SensitiveColumnSettings;
import cn.dbmcp.core.model.SensitiveMatch;
import cn.dbmcp.core.model.SensitiveType;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveColumnMatcherTest {
    private final SensitiveColumnMatcher matcher = new SensitiveColumnMatcher();

    @Test
    void matchesChineseColumnsByContainsAfterNormalization() {
        assertTrue(matcher.matches(null, null, null, "用户_手机号", settings(Map.of(SensitiveType.PHONE, List.of("手机号")))));
        assertTrue(matcher.matches(null, null, null, "家庭住址", settings(Map.of(SensitiveType.ADDRESS, List.of("住址")))));
        assertTrue(matcher.matches(null, null, null, "身份证号码", settings(Map.of(SensitiveType.ID_CARD, List.of("身份证")))));
        assertTrue(matcher.matches(null, null, null, "项目名称", settings(Map.of(SensitiveType.NAME, List.of("名称")))));
        assertTrue(matcher.matches(null, null, null, "登录密码", settings(Map.of(SensitiveType.PASSWORD, List.of("密码")))));
        assertTrue(matcher.matches(null, null, null, "职工号", settings(Map.of(SensitiveType.ACCOUNT_ID, List.of("工号")))));
    }

    @Test
    void matchesClassicAsciiColumnsByContainsWhenKeywordIsAtLeastThreeCharacters() {
        assertTrue(matcher.matches(null, null, null, "customer_phone_no", settings(Map.of(SensitiveType.PHONE, List.of("phone")))));
        assertTrue(matcher.matches(null, null, null, "contactEmail", settings(Map.of(SensitiveType.EMAIL, List.of("email")))));
        assertTrue(matcher.matches(null, null, null, "home_address", settings(Map.of(SensitiveType.ADDRESS, List.of("address")))));
        assertTrue(matcher.matches(null, null, null, "id_card_no", settings(Map.of(SensitiveType.ID_CARD, List.of("idcard")))));
    }

    @Test
    void shortAsciiKeywordsOnlyMatchTokensOrWholeValues() {
        SensitiveColumnSettings settings = settings(Map.of(
                SensitiveType.QQ, List.of("qq"),
                SensitiveType.WECHAT, List.of("wx")
        ));

        assertTrue(matcher.matches(null, null, null, "qq", settings));
        assertTrue(matcher.matches(null, null, null, "user_qq", settings));
        assertTrue(matcher.matches(null, null, null, "userQQ", settings));
        assertTrue(matcher.matches(null, null, null, "QQ号", settings));
        assertTrue(matcher.matches(null, null, null, "contact_wx_id", settings));
        assertFalse(matcher.matches(null, null, null, "userqq", settings));
        assertFalse(matcher.matches(null, null, null, "qqlist", settings));
        assertFalse(matcher.matches(null, null, null, "weixin", settings));
    }

    @Test
    void strictAsciiSensitiveTypesMatchOnlyWholeNamesTrailingTokensOrTokenSequences() {
        SensitiveColumnSettings settings = settings(Map.of(
                SensitiveType.NAME, List.of("name", "paper_title"),
                SensitiveType.PASSWORD, List.of("password", "login_password"),
                SensitiveType.ACCOUNT_ID, List.of("account", "employee_no", "zgh")
        ));

        assertTrue(matcher.matches(null, null, null, "name", settings));
        assertTrue(matcher.matches(null, null, null, "project_name", settings));
        assertTrue(matcher.matches(null, null, null, "paperTitle", settings));
        assertTrue(matcher.matches(null, null, null, "user_name_cn", settings));
        assertTrue(matcher.matches(null, null, null, "display_name_en", settings));
        assertTrue(matcher.matches(null, null, null, "loginPassword", settings));
        assertTrue(matcher.matches(null, null, null, "password_hash", settings));
        assertTrue(matcher.matches(null, null, null, "employee_no", settings));
        assertTrue(matcher.matches(null, null, null, "user_zgh", settings));

        assertFalse(matcher.matches(null, null, null, "filename", settings));
        assertFalse(matcher.matches(null, null, null, "schemaname", settings));
        assertFalse(matcher.matches(null, null, null, "password_hint", settings));
        assertFalse(matcher.matches(null, null, null, "account_status", settings));
        assertFalse(matcher.matches(null, null, null, "title_type", settings));
    }

    @Test
    void scopedOnlyNameRequiresMatchingScopeRule() {
        SensitiveColumnSettings settings = settings(
                Map.of(SensitiveType.NAME, List.of("name")),
                Map.of(SensitiveType.NAME, true),
                Map.of(SensitiveType.NAME, List.of(
                        "table=BIZ_*;column=name",
                        "table=SYS_USER;column=name"
                ))
        );

        assertTrue(matcher.findMatch("crm", "dbo", "BIZ_ORDER", "name", settings).isPresent());
        assertTrue(matcher.findMatch("crm", "dbo", "sys_user", "NAME", settings).isPresent());
        assertTrue(matcher.findMatch("crm", "dbo", "BIZ_ORDER", "project_name", settings).isEmpty());
        assertTrue(matcher.findMatch("crm", "dbo", "SYS_USER", "nickname", settings).isEmpty());
        assertTrue(matcher.findMatch("crm", "dbo", "OTHER_TABLE", "name", settings).isEmpty());
    }

    @Test
    void findMatchReturnsSensitiveTypeKeywordAndMatchedScopeRule() {
        SensitiveMatch match = matcher.findMatch(
                "crm",
                "dbo",
                "BIZ_CUSTOMER",
                "name",
                settings(
                        Map.of(SensitiveType.NAME, List.of("name")),
                        Map.of(SensitiveType.NAME, true),
                        Map.of(SensitiveType.NAME, List.of("table=BIZ_*;column=name"))
                )
        ).orElseThrow();

        assertEquals(SensitiveType.NAME, match.sensitiveType());
        assertEquals("name", match.matchedKeyword());
        assertEquals("table=BIZ_*;column=name", match.matchedScopeRule());
    }

    @Test
    void nonScopedTypesStillMatchWithoutScopeRule() {
        SensitiveColumnSettings settings = settings(
                Map.of(SensitiveType.EMAIL, List.of("email")),
                Map.of(),
                Map.of(SensitiveType.EMAIL, List.of("table=AUDIT_*;column=email"))
        );

        SensitiveMatch match = matcher.findMatch("crm", "dbo", "users", "email", settings).orElseThrow();
        assertEquals(SensitiveType.EMAIL, match.sensitiveType());
        assertEquals("email", match.matchedKeyword());
        assertEquals(null, match.matchedScopeRule());
    }

    @Test
    void findMatchReturnsEmptyWhenNoKeywordMatches() {
        assertTrue(matcher.findMatch("crm", "dbo", "users", "normal_code", settings(Map.of(SensitiveType.PHONE, List.of("phone")))).isEmpty());
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType) {
        return settings(keywordsByType, Map.of(), Map.of());
    }

    private SensitiveColumnSettings settings(Map<SensitiveType, List<String>> keywordsByType,
                                             Map<SensitiveType, Boolean> scopedOnlyTypes,
                                             Map<SensitiveType, List<String>> scopeRulesByType) {
        EnumMap<SensitiveType, String> groupedText = new EnumMap<>(SensitiveType.class);
        EnumMap<SensitiveType, String> scopeRulesText = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            groupedText.put(type, String.join("\n", keywordsByType.getOrDefault(type, List.of())));
            scopeRulesText.put(type, String.join("\n", scopeRulesByType.getOrDefault(type, List.of())));
        }
        return SensitiveColumnSettings.fromGroupedText(groupedText, "", scopedOnlyTypes, scopeRulesText);
    }
}
