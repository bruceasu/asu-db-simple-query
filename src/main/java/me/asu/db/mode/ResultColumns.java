package me.asu.db.mode;

import java.io.Console;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.util.Locale;

final class ResultColumns {
    final String[] labels;
    private final String[] names;

    ResultColumns(ResultSetMetaData metadata, int count) throws SQLException {
        labels = new String[count];
        names = new String[count];
        for (int i = 0; i < count; i++) {
            String name = metadata.getColumnName(i + 1);
            String label = metadata.getColumnLabel(i + 1);
            names[i] = name == null ? "" : name;
            labels[i] = label == null || label.isEmpty() ? names[i] : label;
        }
    }

    int width(int column) {
        return Math.max(1, Math.max(labels[column].length(), names[column].length()));
    }

    int maxWidth() {
        int width = 1;
        for (int i = 0; i < labels.length; i++) width = Math.max(width, width(i));
        return width;
    }

    static void pause() {
        Console console = System.console();
        if (console != null && console.isTerminal()) {
            console.readLine("Press Enter to continue.%n");
        }
    }

    GridValues gridValues(String integerPattern, String decimalPattern) {
        return new GridValues(names, integerPattern, decimalPattern);
    }

    static final class GridValues {
        private final boolean[] identifiers;
        private final DecimalFormat integers;
        private final DecimalFormat decimals;
        private final DecimalFormat ids = new DecimalFormat("#");

        GridValues(String[] names, String integerPattern, String decimalPattern) {
            integers = new DecimalFormat(integerPattern);
            decimals = new DecimalFormat(decimalPattern);
            identifiers = new boolean[names.length];
            for (int i = 0; i < names.length; i++) {
                String name = names[i].toLowerCase(Locale.ROOT);
                identifiers[i] = name.endsWith("id") || name.equals("account") || name.equals("account_no");
            }
        }

        String[] readRow(ResultSet resultSet) throws SQLException {
            String[] row = new String[identifiers.length];
            for (int i = 0; i < row.length; i++) {
                Object value = resultSet.getObject(i + 1);
                if (value instanceof Integer || value instanceof Long || value instanceof Short
                        || value instanceof Byte || value instanceof BigInteger) {
                    row[i] = (identifiers[i] ? ids : integers).format(value);
                } else if (value instanceof Double || value instanceof Float || value instanceof BigDecimal) {
                    row[i] = (identifiers[i] ? ids : decimals).format(value);
                } else {
                    row[i] = value == null ? "<null>" : value.toString();
                }
            }
            return row;
        }
    }
}
