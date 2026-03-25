package cn.dbmcp.core.service;

import cn.dbmcp.core.model.SqlChangeAnalysis;
import cn.dbmcp.core.model.SqlRiskLevel;
import cn.dbmcp.core.model.SqlStatementClass;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlChangeAnalyzerTest {
    private final SqlChangeAnalyzer analyzer = new SqlChangeAnalyzer();

    @Test
    void recognizesSupportedDmlAndDdlStatements() {
        SqlChangeAnalysis insert = analyzer.analyze("INSERT INTO users(id, name) VALUES (1, 'Alice');");
        SqlChangeAnalysis createIndex = analyzer.analyze("CREATE INDEX idx_users_name ON users(name)");
        SqlChangeAnalysis alterAdd = analyzer.analyze("ALTER TABLE users ADD COLUMN nickname VARCHAR(64)");
        SqlChangeAnalysis alterDrop = analyzer.analyze("ALTER TABLE users DROP COLUMN nickname");
        SqlChangeAnalysis rename = analyzer.analyze("RENAME TABLE users TO users_archive");

        assertTrue(insert.supported());
        assertEquals(SqlStatementClass.DML, insert.statementClass());
        assertEquals("INSERT", insert.statementType());
        assertFalse(insert.requiresConfirmation());
        assertEquals(SqlRiskLevel.LOW, insert.riskLevel());

        assertTrue(createIndex.supported());
        assertEquals(SqlStatementClass.DDL, createIndex.statementClass());
        assertEquals("CREATE", createIndex.statementType());
        assertTrue(createIndex.requiresConfirmation());
        assertFalse(createIndex.destructive());
        assertEquals(SqlRiskLevel.MEDIUM, createIndex.riskLevel());

        assertTrue(alterAdd.supported());
        assertEquals(SqlStatementClass.DDL, alterAdd.statementClass());
        assertEquals("ALTER", alterAdd.statementType());
        assertTrue(alterAdd.requiresConfirmation());
        assertFalse(alterAdd.destructive());
        assertEquals(SqlRiskLevel.MEDIUM, alterAdd.riskLevel());

        assertTrue(alterDrop.supported());
        assertTrue(alterDrop.requiresConfirmation());
        assertTrue(alterDrop.destructive());
        assertEquals(SqlRiskLevel.HIGH, alterDrop.riskLevel());

        assertTrue(rename.supported());
        assertEquals("RENAME", rename.statementType());
        assertTrue(rename.requiresConfirmation());
    }

    @Test
    void rejectsUnsupportedOrUnclearSql() {
        SqlChangeAnalysis select = analyzer.analyze("SELECT * FROM users");
        SqlChangeAnalysis multiStatement = analyzer.analyze("UPDATE users SET name = 'A'; DELETE FROM users");
        SqlChangeAnalysis createViewAsSelect = analyzer.analyze("CREATE VIEW active_users AS SELECT * FROM users");
        SqlChangeAnalysis createTableAsSelect = analyzer.analyze("CREATE TABLE users_copy AS SELECT * FROM users");
        SqlChangeAnalysis createUser = analyzer.analyze("CREATE USER demo IDENTIFIED BY 'secret'");
        SqlChangeAnalysis createFunction = analyzer.analyze("CREATE FUNCTION demo() RETURNS INT RETURN 1");
        SqlChangeAnalysis dropSchema = analyzer.analyze("DROP SCHEMA audit CASCADE");
        SqlChangeAnalysis alterModify = analyzer.analyze("ALTER TABLE users MODIFY COLUMN nickname VARCHAR(64)");

        assertFalse(select.supported());
        assertEquals(SqlRiskLevel.BLOCKED, select.riskLevel());

        assertFalse(multiStatement.supported());
        assertTrue(multiStatement.message().contains("单条"));

        assertFalse(createViewAsSelect.supported());
        assertTrue(createViewAsSelect.message().contains("VIEW"));

        assertFalse(createTableAsSelect.supported());
        assertTrue(createTableAsSelect.message().contains("AS SELECT"));

        assertFalse(createUser.supported());
        assertTrue(createUser.message().contains("账号级"));

        assertFalse(createFunction.supported());
        assertTrue(createFunction.message().contains("可编程对象"));

        assertFalse(dropSchema.supported());
        assertTrue(dropSchema.message().contains("数据库级"));

        assertFalse(alterModify.supported());
        assertTrue(alterModify.message().contains("ALTER TABLE ... ADD"));
    }
}
