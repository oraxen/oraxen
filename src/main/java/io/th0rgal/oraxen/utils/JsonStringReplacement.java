package io.th0rgal.oraxen.utils;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/** Escapes JSON strings without rebuilding objects or changing numeric literals. */
final class JsonStringReplacement {
    private static final HexFormat HEX = HexFormat.of();

    private JsonStringReplacement() {
    }

    static void write(InputStream input, OutputStream output) throws IOException {
        var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        char[] escape = {'\\', 'u', '0', '0', '0', '0'};
        int c;
        while ((c = reader.read()) != -1) {
            writer.write(c);
            if (c == '"' || c == '\'') writeString(reader, writer, c, escape);
            else if (c == '/' || c == '#') copyComment(reader, writer, c);
        }
        writer.flush();
    }

    private static void writeString(BufferedReader reader, BufferedWriter writer, int quote, char[] escape)
            throws IOException {
        int c;
        while ((c = reader.read()) != -1) {
            if (c == quote) {
                writer.write(c);
                return;
            }
            if (c == '\\') c = readEscape(reader);
            // JSON uses one escape per UTF-16 code unit, including both halves of a surrogate pair.
            escape[2] = HEX.toHighHexDigit(c >>> 8);
            escape[3] = HEX.toLowHexDigit(c >>> 8);
            escape[4] = HEX.toHighHexDigit(c);
            escape[5] = HEX.toLowHexDigit(c);
            writer.write(escape);
        }
    }

    // Gson's lenient reader accepts //, # and /* ... */ comments containing arbitrary quotes.
    private static void copyComment(BufferedReader reader, BufferedWriter writer, int first) throws IOException {
        boolean block = false;
        if (first == '/') {
            reader.mark(1);
            int next = reader.read();
            if (next != '/' && next != '*') {
                reader.reset();
                return;
            }
            writer.write(next);
            block = next == '*';
        }

        int previous = 0;
        int c;
        while ((c = reader.read()) != -1) {
            writer.write(c);
            if (block && previous == '*' && c == '/') return;
            if (!block && (c == '\r' || c == '\n')) return;
            previous = c;
        }
    }

    private static int readEscape(BufferedReader reader) throws IOException {
        int escaped = reader.read();
        return switch (escaped) {
            case '"', '\'', '\\', '/', '\n' -> escaped;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> {
                int value = 0;
                for (int i = 0; i < 4; i++) {
                    int digit = Character.digit(reader.read(), 16);
                    if (digit < 0) throw new IOException("Invalid JSON Unicode escape");
                    value = value * 16 + digit;
                }
                yield value;
            }
            default -> throw new IOException("Invalid JSON escape");
        };
    }
}
