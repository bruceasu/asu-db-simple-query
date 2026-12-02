package me.asu.db.mode;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class GridMode implements Runnable {
    private final ResultSet resultSet;
    private final ResultSetMetaData metadata;
    private final int columnCount;
    private final int pageSize;
    private final String integerFormat;
    private final String decimalFormat;

    public GridMode(ResultSet resultSet, ResultSetMetaData metadata, int columnCount, int pageSize) {
        this(resultSet, metadata, columnCount, pageSize, "#,##0", "#,##0.######");
    }

    public GridMode(ResultSet resultSet, ResultSetMetaData metadata, int columnCount, int pageSize,
                    String integerFormat, String decimalFormat) {
        this.resultSet = resultSet;
        this.metadata = metadata;
        this.columnCount = columnCount;
        this.pageSize = pageSize < 1 ? 10 : pageSize;
        this.integerFormat = integerFormat;
        this.decimalFormat = decimalFormat;
    }

    @Override
    public void run() {
        try {
            ResultColumns columns = new ResultColumns(metadata, columnCount);
            ResultColumns.GridValues values = columns.gridValues(integerFormat, decimalFormat);
            List<String[]> page = new ArrayList<>();
            int count = 0;
            while (resultSet.next()) {
                if (page.isEmpty() && count > 0) ResultColumns.pause();
                page.add(values.readRow(resultSet));
                count++;
                if (page.size() == pageSize) {
                    writeGrid(System.out, columns, page);
                    page.clear();
                }
            }
            if (!page.isEmpty()) writeGrid(System.out, columns, page);
            System.out.printf("Total fetch %d records.%n", count);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    static void writeGrid(Appendable output, ResultColumns columns, List<String[]> rows) throws IOException {
        int[] widths = new int[columns.labels.length];
        for (int i = 0; i < widths.length; i++) {
            widths[i] = columns.width(i);
        }
        for (String[] row : rows) {
            for (int i = 0; i < widths.length; i++) {
                widths[i] = Math.max(widths[i], row[i].length());
            }
        }

        StringBuilder border = new StringBuilder();
        for (int width : widths) {
            border.append('+').append("-".repeat(width));
        }
        border.append("+\n");

        output.append(border);
        for (int i = 0; i < widths.length; i++) {
            output.append(String.format("|%-" + widths[i] + "s", columns.labels[i]));
        }
        output.append("|\n").append(border);

        for (String[] row : rows) {
            for (int i = 0; i < widths.length; i++) {
                output.append(String.format("|%" + widths[i] + "s", row[i]));
            }
            output.append("|\n");
        }
        output.append(border);
    }
}
