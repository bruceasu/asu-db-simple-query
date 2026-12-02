package me.asu.db;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.ParameterException;
import me.asu.db.editor.*;
import me.asu.db.mode.FileMode;
import me.asu.db.mode.GridMode;
import me.asu.db.mode.GroupMode;

import java.beans.PropertyEditor;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;


public class SimpleQuery implements Runnable {

    private static final Set<String> PARAMETER_TYPES = Set.of(
            "dt", "ts", "dbl", "bd", "str", "i", "l", "s", "b", "d", "t", "f");

    private final SimpleQueryParams params;

    private final Map<Class<?>, PropertyEditor> editors = new HashMap<>();

    public SimpleQuery(SimpleQueryParams params) throws Exception {
        this.params = params;
        initResources();
    }

    public static void main(String[] args) {
        int status = runCli(args);
        if (status != 0) System.exit(status);
    }

    static int runCli(String... args) {
        SimpleQueryParams params = new SimpleQueryParams();
        try {
            commandLine(params).parse(args);
            if (params.help) {
                commandLine(new SimpleQueryParams()).usage();
                return 0;
            }
            if (!params.variables.isEmpty()) {
                throw new ParameterException("Use JDBC ? placeholders with positional arguments instead of --variable.");
            }
            long begin = System.nanoTime();
            new SimpleQuery(params).run();
            System.out.printf("Cost %d ms to process.%n", (System.nanoTime() - begin) / 1_000_000);
            return 0;
        } catch (ParameterException e) {
            System.err.println("Invalid arguments: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            System.err.println("Query failed: " + e.getMessage());
            if (params.verbose) e.printStackTrace(System.err);
            return 2;
        }
    }

    private static JCommander commandLine(SimpleQueryParams params) {
        JCommander commander = JCommander.newBuilder().addObject(params).build();
        commander.setProgramName("SimpleQuery");
        commander.setColumnSize(76);
        return commander;
    }

    public void closeQuietly(AutoCloseable s) {
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
                // Ignore exceptions during closing
            }
        }
    }

    /**
     * 數據源配置
     */
    private void initResources() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            // ignore - MySQL driver not available
        }
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            // ignore - PostgreSQL driver not available
        }

        // number
        editors.put(Long.class, new LongEditor());
        editors.put(Integer.class, new IntegerEditor());
        editors.put(Short.class, new ShortEditor());
        editors.put(Byte.class, new ByteEditor());
        editors.put(Double.class, new DoubleEditor());
        editors.put(Float.class, new FloatEditor());
        editors.put(BigDecimal.class, new BigDecimalEditor());
        editors.put(java.util.Date.class, new DateEditor());

    }


    private Connection getConnection() throws SQLException, IOException {
        Properties dbProp = new Properties();
        Path config = params.dbConfFile == null ? Path.of("jdbc.properties") : params.dbConfFile.toPath();
        if (params.dbConfFile != null || !Files.notExists(config)) {
            try (InputStream input = Files.newInputStream(config)) {
                dbProp.load(input);
            }
        }

        String jdbcUrl = params.jdbcUrl == null ? dbProp.getProperty("jdbcUrl") : params.jdbcUrl;
        if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:")) {
            throw new ParameterException("Supply a JDBC URL with --jdbc-url or the jdbcUrl config property.");
        }
        String username = params.username == null ? dbProp.getProperty("username") : params.username;
        String password = params.password == null ? dbProp.getProperty("password") : params.password;
        if (password == null) {
            password = PasswordReader.readPassword("Password: ");
            if (password == null) throw new IOException("No password supplied before end of input.");
        }
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    @Override
    public void run() {
        try {
            runQuery();
        } catch (IOException | SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private void runQuery() throws IOException, SQLException {
        String sql = params.sql;
        List<String> args = params.sqlArguments == null ? List.of() : params.sqlArguments;
        if (sql == null && !args.isEmpty()) {
            Path input = Path.of(args.getFirst());
            if (!Files.isRegularFile(input)) {
                throw new ParameterException("SQL file not found: " + input);
            }
            sql = Files.readString(input, StandardCharsets.UTF_8);
            if (sql.startsWith("\uFEFF")) sql = sql.substring(1);
            args = args.subList(1, args.size());
        }
        if (sql == null || sql.isBlank()) {
            throw new ParameterException("Supply SQL with --sql or a UTF-8 SQL file.");
        }

        try (Connection connection = getConnection()) {
            if (params.readonly) connection.setReadOnly(true);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setFetchSize(1000);
                setParameters(args.toArray(String[]::new), statement);
                if (statement.execute()) {
                    try (ResultSet result = statement.getResultSet()) {
                        display(result);
                    }
                } else {
                    System.out.printf("Total %d records updated.%n", statement.getUpdateCount());
                }
            }
        }
        System.out.println("===========================================");
    }

    private void display(ResultSet result) throws SQLException {
        ResultSetMetaData metadata = result.getMetaData();
        int columns = metadata.getColumnCount();
        if (params.output != null) {
            new FileMode(result, metadata, columns, params).run();
        } else if (params.group) {
            new GroupMode(result, metadata, columns, params.pageSize).run();
        } else {
            new GridMode(result, metadata, columns, params.pageSize, params.integerFormat, params.floatFormat).run();
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T getValue(Class<T> cls, String text) {
        final PropertyEditor editor = editors.get(cls);
        if (editor == null) return null;
        editor.setAsText(text);
        return (T) editor.getValue();
    }

    private void setParameters(String[] args, PreparedStatement stat) throws SQLException {
        if (args != null && args.length > 0) {
            for (int i = 0; i < args.length; i++) {
                String arg = normalizeParameterArgument(args[i]);
                if (arg != null) {
                    final String substring = arg.substring(arg.indexOf(":") + 1);
                    if (arg.startsWith("dt:")) {
                        java.util.Date d = getValue(java.util.Date.class, substring);
                        if (d != null) {
                            stat.setTimestamp(i + 1, new Timestamp(d.getTime()));
                        } else {
                            stat.setNull(i + 1, JDBCType.TIMESTAMP.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("d:")) {
                        java.util.Date d = getValue(java.util.Date.class, substring);
                        if (d != null) {
                            stat.setDate(i + 1, new Date(d.getTime()));
                        } else {
                            stat.setNull(i + 1, JDBCType.DATE.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("t:")) {
                        java.util.Date d = getValue(java.util.Date.class, substring);
                        if (d != null) {
                            stat.setTime(i + 1, new Time(d.getTime()));
                        } else {
                            stat.setNull(i + 1, JDBCType.TIME.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("ts:")) {
                        if (substring.matches("[+-]?\\d+")) {
                            final long ts = Long.parseLong(substring);
                            stat.setTimestamp(i + 1, new Timestamp(ts));
                        } else {
                            java.util.Date d = getValue(java.util.Date.class, substring);
                            if (d != null) {
                                stat.setTimestamp(i + 1, new Timestamp(d.getTime()));
                            } else {
                                stat.setNull(i + 1, JDBCType.TIMESTAMP.getVendorTypeNumber());
                            }
                        }
                    } else if (arg.startsWith("i:")) {
                        final Integer a = getValue(Integer.class, substring);
                        if (a != null) {
                            stat.setInt(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.INTEGER.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("l:")) {
                        final Long a = getValue(Long.class, substring);
                        if (a != null) {
                            stat.setLong(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.BIGINT.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("s:")) {
                        final Short a = getValue(Short.class, substring);
                        if (a != null) {
                            stat.setShort(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.SMALLINT.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("b:")) {
                        final Byte a = getValue(Byte.class, substring);
                        if (a != null) {
                            stat.setByte(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.TINYINT.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("dbl:")) {
                        final Double a = getValue(Double.class, substring);
                        if (a != null) {
                            stat.setDouble(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.DOUBLE.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("f:")) {
                        final Float a = getValue(Float.class, substring);
                        if (a != null) {
                            stat.setFloat(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.FLOAT.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("bd:")) {
                        final BigDecimal a = getValue(BigDecimal.class, substring);
                        if (a != null) {
                            stat.setBigDecimal(i + 1, a);
                        } else {
                            stat.setNull(i + 1, JDBCType.DECIMAL.getVendorTypeNumber());
                        }
                    } else if (arg.startsWith("str:")) {
                        stat.setString(i + 1, substring);
                    } else {
                        stat.setString(i + 1, arg);
                    }
                } else {
                    stat.setString(i + 1, args[i]);
                }
            }
        }
    }

    private String normalizeParameterArgument(String arg) {
        int firstSeparator = arg.indexOf(':');
        boolean hasLegacyTypePrefix = firstSeparator > 0
                && PARAMETER_TYPES.contains(arg.substring(0, firstSeparator));

        int separator = arg.lastIndexOf(':');
        if (separator >= 0) {
            String type = arg.substring(separator + 1);
            if (PARAMETER_TYPES.contains(type) && (!hasLegacyTypePrefix || type.equals("str"))) {
                return type + ":" + arg.substring(0, separator);
            }
        }
        return null;
    }


}
