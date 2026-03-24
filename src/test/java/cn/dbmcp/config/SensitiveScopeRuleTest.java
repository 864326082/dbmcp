package cn.dbmcp.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveScopeRuleTest {
    @Test
    void parseRoundTripsScopeExpression() {
        SensitiveScopeRule rule = SensitiveScopeRule.parse("database=crm;schema=dbo;table=BIZ_*;column=name");

        assertEquals("crm", rule.databasePattern());
        assertEquals("dbo", rule.schemaPattern());
        assertEquals("BIZ_*", rule.tablePattern());
        assertEquals("name", rule.columnPattern());
        assertEquals("database=crm;schema=dbo;table=BIZ_*;column=name", rule.toExpression());
    }

    @Test
    void wildcardMatchesCaseInsensitively() {
        SensitiveScopeRule rule = new SensitiveScopeRule("CRM", "DBO", "biz_*", "NAME");

        assertTrue(rule.matches("crm", "dbo", "BIZ_USER", "name"));
        assertTrue(rule.matches("CrM", "DbO", "biz_order", "Name"));
        assertFalse(rule.matches("crm", "dbo", "AUDIT_LOG", "name"));
        assertFalse(rule.matches("crm", "dbo", "BIZ_USER", "full_name"));
    }

    @Test
    void blankSegmentsMeanAny() {
        SensitiveScopeRule rule = SensitiveScopeRule.parse("table=SYS_USER");

        assertTrue(rule.matches("crm", "dbo", "SYS_USER", "name"));
        assertTrue(rule.matches(null, null, "sys_user", "login_name"));
        assertFalse(rule.matches("crm", "dbo", "SYS_ROLE", "name"));
        assertEquals("table=SYS_USER", rule.toExpression());
    }

    @Test
    void parseRejectsUnsupportedOrDuplicateKeys() {
        assertThrows(IllegalArgumentException.class, () -> SensitiveScopeRule.parse("cluster=prod;table=users"));
        assertThrows(IllegalArgumentException.class, () -> SensitiveScopeRule.parse("table=users;table=roles"));
        assertThrows(IllegalArgumentException.class, () -> SensitiveScopeRule.parse(" "));
    }
}
