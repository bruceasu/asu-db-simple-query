# Simple Database Query

Run SQL from a terminal and display or export the result. The executable JAR includes JDBC drivers for MySQL and PostgreSQL.

## Build and run

Build with JDK 25 and Maven. The commands below were verified with Maven 3.9.9. The build runs regression tests against an in-memory H2 database.

```sh
mvn clean package
java -jar target/asu-db-simple-query-1.0.0-SNAPSHOT.jar --help
```

## Connect to a database

Create a `jdbc.properties` file in the working directory or pass a file with `-c` / `--config`.

```properties
jdbcUrl=jdbc:postgresql://localhost:5432/appdb
username=app_reader
```

Use `jdbc:mysql://localhost:3306/appdb` for MySQL. The `-j` / `--jdbc-url`, `-u` / `--username`, and `-p` / `--password` options override their corresponding properties. When no password is supplied, the client prompts in the terminal or reads one line from standard input. Set `password=` in the properties file for an intentionally empty password.

The client requests a read-only connection by default. The JDBC driver and database determine how that request is enforced. Use an account with read-only permissions to enforce read-only access. Pass `--readonly false` for writes using an account with the appropriate permissions.

## Run a query

Pass one SQL statement with `-s` / `--sql`, or give a UTF-8 SQL filename as the first positional argument.

```sh
java -jar target/asu-db-simple-query-1.0.0-SNAPSHOT.jar -s "SELECT 1 AS ready"
java -jar target/asu-db-simple-query-1.0.0-SNAPSHOT.jar -s "SELECT ? AS query_value" 42:i
java -jar target/asu-db-simple-query-1.0.0-SNAPSHOT.jar query.sql 42:i
```

The last example expects one `?` placeholder in `query.sql`. Supply one argument per placeholder in order. Write typed values as `value:type`. The client binds these values through JDBC.

| Type suffix | Value |
| --- | --- |
| None or `:str` | String. Append `:str` when the text itself ends with a recognized type suffix. |
| `:i`, `:l`, `:s`, `:b` | Signed 32-, 64-, 16-, or 8-bit integer, respectively |
| `:dbl`, `:f`, `:bd` | Double, float, or arbitrary-precision decimal, respectively |
| `:d`, `:t` | Date (`2021-07-01`) or time (`20:10:30`) |
| `:dt`, `:ts` | Timestamp (`2021-07-01T20:10:30+08:30`). `:ts` also accepts signed Unix epoch milliseconds. |

Text timestamps accept a space or `T` between date and time, optional fractional seconds such as `.123`, and an optional UTC offset such as `Z` or `+08:30`. The client binds timestamps at millisecond precision. Timestamps without an offset use the JVM's local time zone.

## Display and export results

The console uses a grid by default. Use `-g` / `--group` for one labeled block per row. Interactive sessions pause after each page. Set `--page-size` to change the default of 10 rows.

```sh
java -jar target/asu-db-simple-query-1.0.0-SNAPSHOT.jar query.sql 42:i -o results.csv -f csv
```

Use `-o` / `--output-file` to export results and `-f` / `--output-format` to choose a format.

| Format | Output |
| --- | --- |
| `raw` (default) | A text grid, or labeled blocks with `--group` |
| `csv` | A header row and JDBC text values. SQL NULL is written as `<null>`. |
| `json` | One JSON object per row using column labels as keys. Use distinct aliases for repeated labels. `--output-format-pretty-json` formats each object across multiple lines. |

Use `-e` / `--output-charset` to override the JVM's default file encoding. Use `--integer-format` and `--decimal-format` to set Java `DecimalFormat` patterns for grid output.

Exit status is `0` for success or help, `1` for invalid arguments, and `2` for connection, query, or export failures. Use `-V` / `--verbose` to include a stack trace on execution failures.

For Java callers, `MongoExecutor` reads documents by collection and JSON filter. Use it in a try-with-resources block to close the MongoDB client.
