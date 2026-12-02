package me.asu.db.mode;

import com.csvreader.CsvWriter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import me.asu.db.JacksonUtils;
import me.asu.db.SimpleQueryParams;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class FileMode implements Runnable {
    private static final ObjectMapper JSON_MAPPER = JacksonUtils.inernalObjectMapper.copy()
            .setSerializationInclusion(JsonInclude.Include.ALWAYS);

    private final ResultSet resultSet;
    private final ResultSetMetaData metadata;
    private final int columnCount;
    private final SimpleQueryParams params;

    public FileMode(ResultSet resultSet, ResultSetMetaData metadata, int columnCount,
                    SimpleQueryParams params) {
        this.resultSet = resultSet;
        this.metadata = metadata;
        this.columnCount = columnCount;
        this.params = params;
    }

    @Override
    public void run() {
        String format = params.fileFormat == null ? "raw" : params.fileFormat.toLowerCase(Locale.ROOT);
        Charset charset = params.charset == null ? Charset.defaultCharset() : Charset.forName(params.charset);
        Path destination = params.output.toAbsolutePath().normalize();
        if (Files.isDirectory(destination)) {
            throw new IllegalArgumentException("Output path is a directory: " + destination);
        }
        try {
            ResultColumns columns = new ResultColumns(metadata, columnCount);
            Path parent = Files.createDirectories(destination.getParent());
            Path temporary = Files.createTempFile(parent, ".simple-query-", ".tmp");
            int count;
            try {
                try (BufferedWriter writer = Files.newBufferedWriter(temporary, charset)) {
                    count = switch (format) {
                        case "csv" -> writeCsv(writer, columns);
                        case "json" -> writeJson(writer, columns);
                        case "raw" -> writeRaw(writer, columns);
                        default -> throw new IllegalArgumentException("Unsupported output format: " + format);
                    };
                }
                try {
                    Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException | SQLException | RuntimeException e) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupError) {
                    e.addSuppressed(cleanupError);
                }
                throw e;
            }
            System.out.printf("Total fetch %d records.%n", count);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    private int writeCsv(BufferedWriter writer, ResultColumns columns) throws IOException, SQLException {
        int count = 0;
        try (CsvWriter csv = new CsvWriter(writer, ',')) {
            csv.writeRecord(columns.labels, true);
            String[] row = new String[columnCount];
            while (resultSet.next()) {
                for (int i = 0; i < columnCount; i++) {
                    String value = resultSet.getString(i + 1);
                    row[i] = value == null ? "<null>" : value;
                }
                csv.writeRecord(row, true);
                count++;
            }
            // Check close errors before CsvWriter closes the same writer quietly.
            writer.close();
        }
        return count;
    }

    private int writeJson(BufferedWriter writer, ResultColumns columns) throws IOException, SQLException {
        var labels = new HashSet<String>();
        for (String label : columns.labels) {
            if (!labels.add(label)) {
                throw new SQLException("JSON export requires unique column labels. Add a SQL alias for: " + label);
            }
        }
        ObjectWriter json = params.prettyJson ? JSON_MAPPER.writerWithDefaultPrettyPrinter() : JSON_MAPPER.writer();
        int count = 0;
        while (resultSet.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 0; i < columnCount; i++) {
                row.put(columns.labels[i], resultSet.getObject(i + 1));
            }
            writer.write(json.writeValueAsString(row));
            writer.write('\n');
            count++;
        }
        return count;
    }

    private int writeRaw(BufferedWriter writer, ResultColumns columns) throws IOException, SQLException {
        if (params.group) {
            int width = columns.maxWidth();
            int count = 0;
            while (resultSet.next()) {
                GroupMode.writeRecord(writer, resultSet, columns, width, ++count);
            }
            return count;
        }

        ResultColumns.GridValues values = columns.gridValues(params.integerFormat, params.floatFormat);
        List<String[]> rows = new ArrayList<>();
        while (resultSet.next()) {
            rows.add(values.readRow(resultSet));
        }
        if (!rows.isEmpty()) GridMode.writeGrid(writer, columns, rows);
        return rows.size();
    }
}
