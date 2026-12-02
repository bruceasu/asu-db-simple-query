package me.asu.db;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders standard SQL literals for trusted templates. Bind user input with JDBC parameters. */
public class SqlTemplate {
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{([^{}]+)}");

    public static String render(String sql, Map<String, String> vars) {
        if (vars == null || vars.isEmpty()) return sql;

        Map<String, String> literals = new HashMap<>();
        for (Map.Entry<String, String> variable : vars.entrySet()) {
            String[] parts = variable.getKey().split(":", 2);
            String type = parts.length == 2 ? parts[1] : "str";
            if (literals.putIfAbsent(parts[0], literal(variable.getValue(), type)) != null) {
                throw new IllegalArgumentException("Duplicate SQL template variable: " + parts[0]);
            }
        }
        return VARIABLE.matcher(sql).replaceAll(match -> Matcher.quoteReplacement(
                literals.getOrDefault(match.group(1), match.group())));
    }


    private static String literal(String input, String type) {
        return switch (type) {
            case "int", "i" -> Integer.toString(Integer.parseInt(input));
            case "long", "l" -> Long.toString(Long.parseLong(input));
            case "b" -> Byte.toString(Byte.parseByte(input));
            case "s" -> Short.toString(Short.parseShort(input));
            case "dbl", "f", "bd" -> new BigDecimal(input).toString();
            case "bool" -> {
                if ("true".equalsIgnoreCase(input)) yield "TRUE";
                if ("false".equalsIgnoreCase(input)) yield "FALSE";
                throw new IllegalArgumentException("Expected true or false for a boolean SQL template variable");
            }
            case "ts" -> "'" + DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(Long.parseLong(input))) + "'";
            default -> "'" + input.replace("'", "''") + "'";
        };
    }
}
