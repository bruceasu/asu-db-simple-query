package me.asu.db;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;

import static org.junit.Assert.*;

public class SimpleQueryTest {
    @Rule
    public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void reportsHelpUsageAndExecutionExitCodes() {
        Result help = run("-p", "example-secret", "--help");
        assertEquals(0, help.status());
        assertTrue(help.out().contains("Usage: SimpleQuery"));
        assertFalse(help.out().contains("example-secret"));

        Result missingSql = run();
        assertEquals(1, missingSql.status());
        assertTrue(missingSql.err().contains("Supply SQL"));

        Result missingUrl = run("-s", "SELECT 1", "-j", "");
        assertEquals(1, missingUrl.status());
        assertFalse(missingUrl.err().contains("Password"));

        Result sqlError = query("SELECT missing_column");
        assertEquals(2, sqlError.status());
        assertTrue(sqlError.err().contains("Query failed"));
        assertFalse(sqlError.out().contains("Cost"));

        Result namedVariable = query("SELECT ? AS query_value", "--variable", "x=y");
        assertEquals(1, namedVariable.status());
        assertTrue(namedVariable.err().contains("JDBC ? placeholders"));
    }

    @Test
    public void usesJdbcResultTypeForProceduresAndUpdates() {
        Result rows = query("CALL 42");
        assertEquals(rows.err(), 0, rows.status());
        assertTrue(rows.out().contains("Total fetch 1 records."));
        assertTrue(rows.out().contains("42"));

        Result ddl = query("/* multi-line\ncomment */ CREATE TABLE sample (id INT)", "--readonly", "false");
        assertEquals(ddl.err(), 0, ddl.status());
        assertTrue(ddl.out().contains("Total 0 records updated."));
    }

    @Test
    public void loadsSqlAndCredentialsFromFilesAndBindsValues() throws Exception {
        Path script = files.newFile("query.sql").toPath();
        Files.writeString(script, "\uFEFFSELECT CAST(? AS INTEGER) AS num, CAST(? AS VARCHAR) AS text");
        Path config = files.newFile("jdbc.properties").toPath();
        Files.writeString(config, "jdbcUrl=jdbc:h2:mem:query\nusername=sa\npassword=\n");
        Result result = run("-c", config.toString(), script.toString(), "1234:i", "one:two:str");
        assertEquals(result.err(), 0, result.status());
        assertTrue(result.out().contains("one:two"));
        assertFalse(result.err().contains("Password"));

        Result missingConfig = query("SELECT 1", "-c", script.resolveSibling("missing.properties").toString());
        assertEquals(2, missingConfig.status());
        assertTrue(missingConfig.err().contains("missing.properties"));
    }

    @Test
    public void bindsOffsetTimestampsAndRejectsInvalidDates() {
        Result valid = query("SELECT CAST(? AS TIMESTAMP WITH TIME ZONE) = "
                        + "TIMESTAMP WITH TIME ZONE '2021-07-01 11:40:30.125Z' AS matches",
                "ts:2021-07-01T20:10:30.125+08:30");
        assertEquals(valid.err(), 0, valid.status());
        assertTrue(valid.out().contains("true"));

        Result invalid = query("SELECT CAST(? AS DATE)", "d:2021-02-30");
        assertEquals(2, invalid.status());
        assertTrue(invalid.err().contains("Invalid date or time"));
    }

    @Test
    public void rendersAllRowsWithOneRowPagesAndUsesGridPatterns() {
        Result grid = query("SELECT X AS amount FROM SYSTEM_RANGE(1, 3)", "--page-size", "1",
                "--integer-format", "000");
        assertEquals(grid.err(), 0, grid.status());
        assertTrue(grid.out().contains("001"));
        assertTrue(grid.out().contains("003"));
        assertFalse(grid.out().contains("Press Enter"));

        Result grouped = query("SELECT X FROM SYSTEM_RANGE(1, 3)", "--page-size", "1", "--group");
        assertEquals(grouped.err(), 0, grouped.status());
        assertTrue(grouped.out().contains("RECORD 3:"));
    }

    @Test
    public void exportsExactCsvAndPreservesJsonNumbersAndNulls() throws Exception {
        Path csv = files.getRoot().toPath().resolve("nested/rows.csv");
        String values = "SELECT 123456.123456789 AS \"amount\", '  value  ' AS \"text\", NULL AS \"missing\"";
        Result csvResult = query(values, "-f", "csv", "-o", csv.toString());
        assertEquals(csvResult.err(), 0, csvResult.status());
        assertEquals("amount,text,missing\n123456.123456789,\"  value  \",<null>\n",
                Files.readString(csv).replace("\r\n", "\n"));

        Path json = csv.resolveSibling("rows.jsonl");
        Files.writeString(json, "prior export");
        Result jsonResult = query("SELECT CAST(9007199254740993 AS BIGINT) AS \"id\", "
                        + "123456.123456789 AS \"amount\", NULL AS \"missing\"", "-f", "json", "-o", json.toString());
        assertEquals(jsonResult.err(), 0, jsonResult.status());
        assertEquals("{\"id\":9007199254740993,\"amount\":123456.123456789,\"missing\":null}\n", Files.readString(json));
    }

    @Test
    public void leavesExistingOutputInPlaceWhenExportFails() throws Exception {
        Path output = files.newFile("rows.jsonl").toPath();
        Files.writeString(output, "prior export");
        Result result = query("SELECT 1 AS duplicate, 2 AS duplicate", "-f", "json", "-o", output.toString());
        assertEquals(2, result.status());
        assertTrue(result.err().contains("unique column labels"));
        assertEquals("prior export", Files.readString(output));

        Result badEncoding = query("SELECT 'é' AS text", "-f", "csv", "-e", "US-ASCII", "-o", output.toString());
        assertEquals(2, badEncoding.status());
        assertEquals("prior export", Files.readString(output));
    }

    @Test
    public void readsOnePasswordLineWithoutClosingInput() throws Exception {
        InputStream original = System.in;
        try {
            System.setIn(new ByteArrayInputStream("secret\r\nnext\n".getBytes(StandardCharsets.UTF_8)));
            assertEquals("secret", PasswordReader.readPassword(null));
            assertEquals('n', System.in.read());
        } finally {
            System.setIn(original);
        }
    }

    @Test
    public void rendersTemplateTimestampsAndDoesNotExpandValuesAsVariables() {
        assertEquals("'${other}', 42, '1970-01-01T00:00:00Z'", SqlTemplate.render("${text}, ${other}, ${time}",
                Map.of("text", "${other}", "other:i", "42", "time:ts", "0")));
        assertThrows(IllegalArgumentException.class, () -> SqlTemplate.render("${flag}", Map.of("flag:bool", "yes")));
    }

    @Test
    public void normalizesJsonOffsetsToUtc() {
        assertEquals(OffsetDateTime.parse("2021-07-01T11:40:30Z"),
                JacksonUtils.deserialize("\"2021-07-01T20:10:30+08:30\"", OffsetDateTime.class));
        assertEquals(Instant.parse("2021-07-01T11:40:30Z"),
                JacksonUtils.deserialize("\"2021/07/01 20:10:30+0830\"", Instant.class));
    }

    private Result query(String sql, String... options) {
        String[] args = new String[options.length + 8];
        String[] base = {"-j", "jdbc:h2:mem:test", "-u", "sa", "-p", "test-only", "-s", sql};
        System.arraycopy(base, 0, args, 0, base.length);
        System.arraycopy(options, 0, args, base.length, options.length);
        return run(args);
    }

    private Result run(String... args) {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        try (PrintStream stdout = new PrintStream(out, true, StandardCharsets.UTF_8);
             PrintStream stderr = new PrintStream(err, true, StandardCharsets.UTF_8)) {
            System.setOut(stdout);
            System.setErr(stderr);
            int status = SimpleQuery.runCli(args);
            return new Result(status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    private record Result(int status, String out, String err) {}
}
