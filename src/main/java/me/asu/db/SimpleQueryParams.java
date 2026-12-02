package me.asu.db;

import com.beust.jcommander.DynamicParameter;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.converters.PathConverter;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SimpleQueryParams {


    @Parameter(names = {"-h", "--help"},
               description = "Show usage and exit.",
               help = true,
               order = 0)
    public boolean help = false;


    @Parameter(names = {"-c", "--config"},
               description = "JDBC properties file. Defaults to jdbc.properties in the working directory if present.",
               order = 1
    )
    public File dbConfFile;

    @Parameter(names={"-u", "--username"},
               description = "JDBC username. Overrides the config file.",
               order = 1)
    public String username;

    @Parameter(names={"-p", "--password"},
               description = "JDBC password. Overrides the config file.",
               order = 1)
    public String password;

    @Parameter(names={"-j", "--jdbc-url"},
               description = "JDBC URL. Overrides the config file.",
               order = 1)
    public String jdbcUrl;

    @Parameter(names = {"-s", "--sql"},
               description = "Inline SQL. Otherwise, the first positional argument is a UTF-8 SQL file.",
               order = 2)
    public String sql;

    @Parameter(names = {"--readonly"},
               description = "Request a read-only JDBC connection (true or false).",
               order = 3, arity = 1)
    public boolean readonly = true;

    @Parameter(names = {"-g", "--group"},
               description = "Display query result in group.",
               order = 4)
    public boolean group = false;

    @Parameter(names = {"-o", "--output-file"},
               description = "write the result to file.",
               converter = PathConverter.class,
               order = 5)
    public Path output;

    @Parameter(names = {"-e","--output-charset"},
               description = "The output file charset, default is dependent on system/file.encoding setting.",
               order = 5)
    public String charset = Charset.defaultCharset().name();

    @Parameter(names = {"-f","--output-format"},
               description = "The output file format, support raw, csv and json.",
               order = 5)
    public String fileFormat = "raw";

    @Parameter(names = {"--output-format-pretty-json"},
               description = "Pretty the output if output to a json file.",
               order = 5)
    public boolean prettyJson = false;


    @Parameter(names = {"--integer-format"},
               description = "DecimalFormat pattern for integers in grid output.",
               order = 6)
    public String integerFormat = "#,##0";

    @Parameter(names = {"--decimal-format"},
               description = "DecimalFormat pattern for decimals in grid output.",
               order = 6)
    public String floatFormat = "#,##0.######";
    @Parameter(names = {"--page-size"}, description = "Rows per console page. Values below one use the default.")
    public int pageSize = 10;

    @Parameter(
            description = "[SQL file if --sql is omitted] [values for JDBC ? parameters]")
    public List<String> sqlArguments;

    @DynamicParameter(names = {"-v", "--variable"}, hidden = true)
    public Map<String, String> variables = new HashMap<>();

    @Parameter(names = {"-V","--verbose"}, description = "Show a stack trace on query failure.", order = 8)
    public boolean verbose = false;
}
