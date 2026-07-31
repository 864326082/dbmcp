package cn.dbmcp.core.service;

import cn.dbmcp.core.model.SqlQueryAnalysis;
import cn.dbmcp.core.model.SqlRiskLevel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlQueryAnalyzerTest {
    private final SqlQueryAnalyzer analyzer = new SqlQueryAnalyzer();

    @Test
    void acceptsSelectWithCteJoinAndParameters() {
        SqlQueryAnalysis analysis = analyzer.analyze("WITH active AS (SELECT id, email FROM users WHERE state = ?) SELECT a.id, a.email FROM active a");

        assertTrue(analysis.supported());
        assertTrue(analysis.readOnly());
        assertEquals("WITH", analysis.statementType());
        assertEquals(SqlRiskLevel.LOW, analysis.riskLevel());
        assertTrue(analysis.statementHash().matches("[0-9a-f]{64}"));
    }

    @Test
    void rejectsWritesControlCommandsLocksAndMultipleStatements() {
        assertBlocked("INSERT INTO users(id) VALUES (?)");
        assertBlocked("SELECT * INTO backup_users FROM users");
        assertBlocked("SELECT * FROM users FOR UPDATE");
        assertBlocked("SELECT * FROM users LOCK IN SHARE MODE");
        assertBlocked("SELECT * FROM users; DELETE FROM users");
        assertBlocked("UPDATE users SET name = 'Alice'");
        assertBlocked("SHOW TABLES");
    }

    @Test
    void ignoresForbiddenWordsInsideStringsAndComments() {
        SqlQueryAnalysis stringAnalysis = analyzer.analyze("SELECT 'UPDATE users SET password = secret' AS note FROM users");
        SqlQueryAnalysis commentAnalysis = analyzer.analyze("SELECT id FROM users /* DELETE FROM users */ WHERE note = 'LOCK'");

        assertTrue(stringAnalysis.supported());
        assertTrue(commentAnalysis.supported());
    }

    @Test
    void quotedIdentifiersAreNotTreatedAsSqlCommands() {
        assertTrue(analyzer.analyze("SELECT [UPDATE], `DELETE`, \"LOCK\" FROM [SELECT]").supported());
    }

    @Test
    void rejectsUnterminatedLiteralsAndOversizedSql() {
        assertBlocked("SELECT 'not closed FROM users");
        assertBlocked("SELECT " + "x".repeat(64 * 1024));
    }

    private void assertBlocked(String sql) {
        SqlQueryAnalysis analysis = analyzer.analyze(sql);
        assertFalse(analysis.supported(), sql);
        assertEquals(SqlRiskLevel.BLOCKED, analysis.riskLevel(), sql);
    }
}
