package me.asu.db.mode;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;

public class GroupMode implements Runnable {
    private final ResultSet resultSet;
    private final ResultSetMetaData metadata;
    private final int columnCount;
    private final int pageSize;

    public GroupMode(ResultSet resultSet, ResultSetMetaData metadata, int columnCount, int pageSize) {
        this.resultSet = resultSet;
        this.metadata = metadata;
        this.columnCount = columnCount;
        this.pageSize = pageSize < 1 ? 10 : pageSize;
    }

    @Override
    public void run() {
        try {
            ResultColumns columns = new ResultColumns(metadata, columnCount);
            int width = columns.maxWidth();
            int count = 0;
            while (resultSet.next()) {
                if (count > 0 && count % pageSize == 0) ResultColumns.pause();
                writeRecord(System.out, resultSet, columns, width, ++count);
            }
            System.out.printf("Total fetch %d records.%n", count);
        } catch (IOException | SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    static void writeRecord(Appendable output, ResultSet resultSet, ResultColumns columns, int width,
                            int recordNumber) throws SQLException, IOException {
        output.append("RECORD ").append(Integer.toString(recordNumber)).append(":\n");
        String format = "%" + width + "s: %s\n";
        for (int i = 0; i < columns.labels.length; i++) {
            output.append(String.format(format, columns.labels[i], resultSet.getObject(i + 1)));
        }
        output.append("-------------------------------------------\n");
    }
}
