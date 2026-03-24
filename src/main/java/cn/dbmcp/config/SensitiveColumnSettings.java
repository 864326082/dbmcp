package cn.dbmcp.config;

import cn.dbmcp.core.model.SensitiveType;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record SensitiveColumnSettings(Map<SensitiveType, List<String>> keywordGroups,
                                      List<String> uncategorizedKeywords,
                                      Set<SensitiveType> scopedOnlyTypes,
                                      Map<SensitiveType, List<SensitiveScopeRule>> scopeRulesByType) {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, List<String>>> JSON_MAP_TYPE = new TypeReference<>() {
    };
    private static final TypeReference<List<String>> JSON_STRING_LIST_TYPE = new TypeReference<>() {
    };
    private static final String UNCATEGORIZED_KEY = "_uncategorized";
    private static final Map<SensitiveType, List<String>> DEFAULT_KEYWORDS = createDefaultKeywords();
    private static final Set<SensitiveType> DEFAULT_SCOPED_ONLY_TYPES = EnumSet.of(SensitiveType.NAME);
    private static final Map<SensitiveType, List<SensitiveScopeRule>> DEFAULT_SCOPE_RULES = createDefaultScopeRules();
    private static final Map<String, SensitiveType> DEFAULT_KEYWORD_INDEX = createDefaultKeywordIndex();

    public SensitiveColumnSettings {
        EnumMap<SensitiveType, List<String>> normalizedGroups = new EnumMap<>(SensitiveType.class);
        int keywordCount = 0;
        for (SensitiveType type : SensitiveType.values()) {
            List<String> values = sanitize(keywordGroups == null ? List.of() : keywordGroups.get(type));
            normalizedGroups.put(type, List.copyOf(values));
            keywordCount += values.size();
        }
        List<String> normalizedUncategorized = List.copyOf(sanitize(uncategorizedKeywords));
        if (keywordCount == 0) {
            throw new IllegalArgumentException("At least one sensitive keyword is required.");
        }
        EnumSet<SensitiveType> normalizedScopedOnlyTypes = scopedOnlyTypes == null || scopedOnlyTypes.isEmpty()
                ? EnumSet.noneOf(SensitiveType.class)
                : EnumSet.copyOf(scopedOnlyTypes);
        EnumMap<SensitiveType, List<SensitiveScopeRule>> normalizedScopeRules = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            normalizedScopeRules.put(type, List.copyOf(sanitizeScopeRules(scopeRulesByType == null ? List.of() : scopeRulesByType.get(type))));
        }
        keywordGroups = Collections.unmodifiableMap(normalizedGroups);
        uncategorizedKeywords = normalizedUncategorized;
        scopedOnlyTypes = Collections.unmodifiableSet(normalizedScopedOnlyTypes);
        scopeRulesByType = Collections.unmodifiableMap(normalizedScopeRules);
    }

    public static SensitiveColumnSettings defaults() {
        return new SensitiveColumnSettings(DEFAULT_KEYWORDS, List.of(), DEFAULT_SCOPED_ONLY_TYPES, DEFAULT_SCOPE_RULES);
    }

    public static SensitiveColumnSettings fromStoredValue(String value) {
        if (value == null || value.isBlank()) {
            return new SensitiveColumnSettings(DEFAULT_KEYWORDS, List.of(), Set.of(), Map.of());
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("{")) {
            return fromJson(trimmed);
        }
        return fromLegacyText(trimmed);
    }

    public static SensitiveColumnSettings fromText(String value) {
        return fromLegacyText(value);
    }

    public static SensitiveColumnSettings fromGroupedText(Map<SensitiveType, String> groupedText,
                                                          String uncategorizedText) {
        return fromGroupedText(groupedText, uncategorizedText, Map.of(), Map.of());
    }

    public static SensitiveColumnSettings fromGroupedText(Map<SensitiveType, String> groupedText,
                                                          String uncategorizedText,
                                                          Map<SensitiveType, Boolean> scopedOnlySelection,
                                                          Map<SensitiveType, String> scopeRulesText) {
        EnumMap<SensitiveType, List<String>> groupedKeywords = new EnumMap<>(SensitiveType.class);
        EnumMap<SensitiveType, List<SensitiveScopeRule>> parsedScopeRules = new EnumMap<>(SensitiveType.class);
        EnumSet<SensitiveType> parsedScopedOnlyTypes = EnumSet.noneOf(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            String text = groupedText == null ? null : groupedText.get(type);
            groupedKeywords.put(type, sanitize(splitLines(text)));
            String scopeText = scopeRulesText == null ? null : scopeRulesText.get(type);
            parsedScopeRules.put(type, parseScopeRulesText(scopeText));
            if (Boolean.TRUE.equals(scopedOnlySelection == null ? null : scopedOnlySelection.get(type))) {
                parsedScopedOnlyTypes.add(type);
            }
        }
        List<String> uncategorized = sanitize(splitLines(uncategorizedText));
        return new SensitiveColumnSettings(groupedKeywords, uncategorized, parsedScopedOnlyTypes, parsedScopeRules);
    }

    public List<String> keywords(SensitiveType sensitiveType) {
        return keywordGroups.getOrDefault(sensitiveType, List.of());
    }

    public String keywordsText(SensitiveType sensitiveType) {
        return String.join("\n", keywords(sensitiveType));
    }

    public String uncategorizedKeywordsText() {
        return String.join("\n", uncategorizedKeywords);
    }

    public boolean isScopedOnly(SensitiveType sensitiveType) {
        return scopedOnlyTypes.contains(sensitiveType);
    }

    public List<SensitiveScopeRule> scopeRules(SensitiveType sensitiveType) {
        return scopeRulesByType.getOrDefault(sensitiveType, List.of());
    }

    public String scopeRulesText(SensitiveType sensitiveType) {
        return scopeRules(sensitiveType).stream()
                .map(SensitiveScopeRule::toExpression)
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
    }

    public boolean hasUncategorizedKeywords() {
        return !uncategorizedKeywords.isEmpty();
    }

    public void validateForSave() {
        if (hasUncategorizedKeywords()) {
            throw new IllegalArgumentException("There are imported keywords that still need manual categorization.");
        }
    }

    public String toStoredValue() {
        try {
            LinkedHashMap<String, List<String>> payload = new LinkedHashMap<>();
            for (SensitiveType type : SensitiveType.values()) {
                payload.put(type.name(), keywords(type));
            }
            if (!uncategorizedKeywords.isEmpty()) {
                payload.put(UNCATEGORIZED_KEY, uncategorizedKeywords);
            }
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize sensitive column settings.", ex);
        }
    }

    public static List<String> defaultKeywords(SensitiveType type) {
        return DEFAULT_KEYWORDS.getOrDefault(type, List.of());
    }

    public static Set<SensitiveType> defaultScopedOnlyTypes() {
        return Collections.unmodifiableSet(DEFAULT_SCOPED_ONLY_TYPES);
    }

    public static List<SensitiveScopeRule> defaultScopeRules(SensitiveType type) {
        return DEFAULT_SCOPE_RULES.getOrDefault(type, List.of());
    }

    public String toStoredScopedOnlyTypesValue() {
        try {
            List<String> values = scopedOnlyTypes.stream()
                    .map(SensitiveType::name)
                    .sorted()
                    .toList();
            return OBJECT_MAPPER.writeValueAsString(values);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize scoped-only sensitive types.", ex);
        }
    }

    public String toStoredScopeRulesValue() {
        try {
            LinkedHashMap<String, List<String>> payload = new LinkedHashMap<>();
            for (SensitiveType type : SensitiveType.values()) {
                payload.put(type.name(), scopeRules(type).stream().map(SensitiveScopeRule::toExpression).toList());
            }
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize sensitive scope rules.", ex);
        }
    }

    public SensitiveColumnSettings withScopeConfiguration(Set<SensitiveType> newScopedOnlyTypes,
                                                          Map<SensitiveType, List<SensitiveScopeRule>> newScopeRulesByType) {
        return new SensitiveColumnSettings(keywordGroups, uncategorizedKeywords, newScopedOnlyTypes, newScopeRulesByType);
    }

    public static Set<SensitiveType> scopedOnlyTypesFromStoredValue(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        try {
            EnumSet<SensitiveType> types = EnumSet.noneOf(SensitiveType.class);
            for (String item : OBJECT_MAPPER.readValue(value, JSON_STRING_LIST_TYPE)) {
                if (item == null || item.isBlank()) {
                    continue;
                }
                types.add(SensitiveType.valueOf(item.trim()));
            }
            return types;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Scoped-only sensitive types are not valid JSON.", ex);
        }
    }

    public static Map<SensitiveType, List<SensitiveScopeRule>> scopeRulesFromStoredValue(String value) {
        EnumMap<SensitiveType, List<SensitiveScopeRule>> rules = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            rules.put(type, List.of());
        }
        if (value == null || value.isBlank()) {
            return rules;
        }
        try {
            Map<String, List<String>> payload = OBJECT_MAPPER.readValue(value, JSON_MAP_TYPE);
            for (SensitiveType type : SensitiveType.values()) {
                List<String> expressions = payload.get(type.name());
                if (expressions == null || expressions.isEmpty()) {
                    continue;
                }
                List<SensitiveScopeRule> parsedRules = new ArrayList<>(expressions.size());
                for (String expression : expressions) {
                    parsedRules.add(SensitiveScopeRule.parse(expression));
                }
                rules.put(type, List.copyOf(parsedRules));
            }
            return rules;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Sensitive scope rules are not valid JSON.", ex);
        }
    }

    private static SensitiveColumnSettings fromJson(String json) {
        try {
            Map<String, List<String>> payload = OBJECT_MAPPER.readValue(json, JSON_MAP_TYPE);
            EnumMap<SensitiveType, List<String>> groupedKeywords = new EnumMap<>(SensitiveType.class);
            for (SensitiveType type : SensitiveType.values()) {
                groupedKeywords.put(type, sanitize(payload.get(type.name())));
            }
            return new SensitiveColumnSettings(groupedKeywords, sanitize(payload.get(UNCATEGORIZED_KEY)), Set.of(), Map.of());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Sensitive keyword settings are not valid JSON.", ex);
        }
    }

    private static SensitiveColumnSettings fromLegacyText(String value) {
        List<String> keywords = sanitize(splitLines(value));
        if (keywords.isEmpty()) {
            throw new IllegalArgumentException("At least one sensitive keyword is required.");
        }
        EnumMap<SensitiveType, List<String>> groupedKeywords = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            groupedKeywords.put(type, new ArrayList<>());
        }
        List<String> uncategorized = new ArrayList<>();
        for (String keyword : keywords) {
            SensitiveType type = DEFAULT_KEYWORD_INDEX.get(normalizeKeyword(keyword));
            if (type == null) {
                uncategorized.add(keyword);
            } else {
                groupedKeywords.get(type).add(keyword);
            }
        }
        return new SensitiveColumnSettings(groupedKeywords, uncategorized, Set.of(), Map.of());
    }

    private static Map<SensitiveType, List<String>> createDefaultKeywords() {
        EnumMap<SensitiveType, List<String>> keywords = new EnumMap<>(SensitiveType.class);
        keywords.put(SensitiveType.PHONE, List.of(
                "手机", "手机号", "手机号码", "电话", "电话号码", "联系电话", "联系方式",
                "mobile", "mobileno", "mobilephone", "phone", "phoneno", "tel", "telephone",
                "contact", "contactphone", "cellphone", "sjh", "lxdh"
        ));
        keywords.put(SensitiveType.EMAIL, List.of(
                "邮箱", "电子邮箱", "邮件", "email", "mail", "emailaddress"
        ));
        keywords.put(SensitiveType.ID_CARD, List.of(
                "身份证", "身份证号", "证件号", "idcard", "identitycard", "identityno", "idno", "certno", "sfz", "sfzh"
        ));
        keywords.put(SensitiveType.QQ, List.of(
                "qq", "qq号", "qq号码"
        ));
        keywords.put(SensitiveType.WECHAT, List.of(
                "微信", "微信号", "wechat", "weixin", "wx", "wxid"
        ));
        keywords.put(SensitiveType.ADDRESS, List.of(
                "地址", "住址", "家庭住址", "家庭地址", "联系地址", "收货地址",
                "address", "addr", "homeaddress", "residentialaddress", "jtzz"
        ));
        keywords.put(SensitiveType.NAME, List.of(
                "姓名", "人名", "名称", "名字", "项目名", "项目名称", "论文名", "论文名称",
                "专利名", "专利名称", "课题名称", "标题", "题名", "主题",
                "name", "full_name", "real_name", "display_name", "project_name",
                "paper_name", "paper_title", "patent_name", "patent_title", "subject", "title"
        ));
        keywords.put(SensitiveType.PASSWORD, List.of(
                "密码", "登录密码", "用户密码", "数据库密码", "口令",
                "password", "passwd", "pwd", "passphrase", "login_password", "user_password", "db_password"
        ));
        keywords.put(SensitiveType.ACCOUNT_ID, List.of(
                "账号", "账户", "登录账号", "登录账户", "工号", "职工号", "员工号", "学号",
                "账号编号", "用户编号",
                "account", "account_id", "account_no", "account_code", "login_name", "login_id",
                "user_id", "user_code", "employee_id", "employee_no", "staff_id", "staff_no",
                "job_no", "work_no", "zgh"
        ));
        return Collections.unmodifiableMap(keywords);
    }

    private static Map<String, SensitiveType> createDefaultKeywordIndex() {
        Map<String, SensitiveType> index = new LinkedHashMap<>();
        for (SensitiveType type : SensitiveType.values()) {
            for (String keyword : DEFAULT_KEYWORDS.getOrDefault(type, List.of())) {
                index.put(normalizeKeyword(keyword), type);
            }
        }
        return Collections.unmodifiableMap(index);
    }

    private static Map<SensitiveType, List<SensitiveScopeRule>> createDefaultScopeRules() {
        EnumMap<SensitiveType, List<SensitiveScopeRule>> scopeRules = new EnumMap<>(SensitiveType.class);
        for (SensitiveType type : SensitiveType.values()) {
            scopeRules.put(type, List.of());
        }
        scopeRules.put(SensitiveType.NAME, List.of(
                new SensitiveScopeRule(null, null, "BIZ_*", "name"),
                new SensitiveScopeRule(null, null, "SYS_USER", "name")
        ));
        return Collections.unmodifiableMap(scopeRules);
    }

    private static List<String> splitLines(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return List.of(value.split("\\R"));
    }

    private static List<String> sanitize(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                unique.add(trimmed);
            }
        }
        return new ArrayList<>(unique);
    }

    private static List<SensitiveScopeRule> sanitizeScopeRules(List<SensitiveScopeRule> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<SensitiveScopeRule> unique = new LinkedHashSet<>();
        for (SensitiveScopeRule value : values) {
            if (value != null) {
                unique.add(value);
            }
        }
        return new ArrayList<>(unique);
    }

    private static List<SensitiveScopeRule> parseScopeRulesText(String value) {
        List<String> lines = splitLines(value);
        if (lines.isEmpty()) {
            return List.of();
        }
        List<SensitiveScopeRule> rules = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line == null || line.isBlank()) {
                continue;
            }
            try {
                rules.add(SensitiveScopeRule.parse(line));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid scope rule on line " + (index + 1) + ": " + ex.getMessage(), ex);
            }
        }
        return sanitizeScopeRules(rules);
    }

    private static String normalizeKeyword(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).trim();
        StringBuilder builder = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char current = normalized.charAt(i);
            if (Character.isLetterOrDigit(current) || Character.UnicodeScript.of(current) == Character.UnicodeScript.HAN) {
                builder.append(Character.toLowerCase(current));
            }
        }
        return builder.toString();
    }
}
