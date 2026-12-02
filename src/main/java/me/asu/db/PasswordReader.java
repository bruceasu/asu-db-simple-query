package me.asu.db;

import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.util.Arrays;

public class PasswordReader {
    public static String readPassword(String prompt) {
        final Console console = System.console();
        return console == null || !console.isTerminal() ? readFromStdin(prompt) : readFromConsole(console, prompt);
    }

    private static String readFromStdin(String prompt) {
        if (prompt != null) {
            System.err.print(prompt);
            System.err.flush();
        }
        try {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            int ch;
            while ((ch = System.in.read()) != -1 && ch != '\n') {
                line.write(ch);
            }
            if (ch == -1 && line.size() == 0) return null;
            String password = line.toString(Charset.defaultCharset());
            return password.endsWith("\r") ? password.substring(0, password.length() - 1) : password;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read password from standard input", e);
        }
    }

    private static String readFromConsole(Console console, String prompt) {
        char[] password = console.readPassword("%s", prompt == null ? "" : prompt);
        if (password == null) return null;
        try {
            return new String(password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

}
