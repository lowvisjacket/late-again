package io.github.lowvisjacket.lateagain.logic.gtfs;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads a static GTFS zip (stops.txt, shapes.txt, trips.txt, ...) in a single streaming pass.
 * <p>
 * Rows are handed to you one at a time as {@code header -> value} maps, so big files like
 * stop_times.txt never have to fit in memory. Zip entries arrive in whatever order the zip
 * stores them, so don't rely on one file being read before another: collect what you need
 * from each handler and combine afterwards.
 *
 * <pre>{@code
 * GTFSZipReader.read(zipStream, Map.of(
 *         "stops.txt",  row -> ... row.get("stop_id"), row.get("stop_lat") ...,
 *         "shapes.txt", row -> ...));
 * }</pre>
 */
public final class GTFSZipReader {

    private GTFSZipReader() {}

    /**
     * Streams through the zip once. For every entry whose name has a handler, parses it as CSV
     * and calls the handler for each data row. Entries without a handler are skipped.
     * Handler keys are matched against the entry's file name ("stops.txt"), ignoring any folder prefix.
     * The zip stream is closed when done.
     */
    public static void read(InputStream zip, Map<String, Consumer<Map<String, String>>> handlers) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(zip)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                Consumer<Map<String, String>> handler = handlers.get(fileName(entry.getName()));
                if (handler == null) continue;

                // CsvParser must not close the zip stream, or the remaining entries become unreadable
                Reader reader = new InputStreamReader(new NonClosingInputStream(zis), StandardCharsets.UTF_8);
                CsvParser.parse(reader, handler);
            }
        }
    }

    /** Convenience for reading a single file out of the zip. */
    public static void read(InputStream zip, String fileName, Consumer<Map<String, String>> handler) throws IOException {
        read(zip, Map.of(fileName, handler));
    }

    private static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Minimal RFC 4180 CSV parser: quoted fields, escaped quotes (""), commas and newlines inside quotes. */
    public static final class CsvParser {

        private CsvParser() {}

        /**
         * Reads a CSV with a header row and calls the handler once per data row.
         * Blank lines are skipped. Missing trailing values come back as "", extra values are ignored.
         */
        public static void parse(Reader reader, Consumer<Map<String, String>> handler) throws IOException {
            PushbackReader in = new PushbackReader(new BufferedReader(reader), 1);
            skipBom(in);

            List<String> header = readRecord(in);
            if (header == null) return;
            header = header.stream().map(String::trim).toList();

            List<String> record;
            while ((record = readRecord(in)) != null) {
                if (record.size() == 1 && record.get(0).isEmpty()) continue; // blank line

                Map<String, String> row = new LinkedHashMap<>();
                for (int i = 0; i < header.size(); i++) {
                    row.put(header.get(i), i < record.size() ? record.get(i) : "");
                }
                handler.accept(row);
            }
        }

        /** Splits one line of CSV text into fields. Handy for tests and one-offs. */
        public static List<String> parseLine(String line) throws IOException {
            List<String> fields = readRecord(new PushbackReader(new StringReader(line), 1));
            return fields == null ? List.of() : fields;
        }

        /** Reads one record (which can span several lines if a quoted field has a newline). Null at end of input. */
        private static List<String> readRecord(PushbackReader in) throws IOException {
            int c = in.read();
            if (c == -1) return null;
            in.unread(c);

            List<String> fields = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean inQuotes = false;

            while ((c = in.read()) != -1) {
                if (inQuotes) {
                    if (c == '"') {
                        int next = in.read();
                        if (next == '"') {
                            field.append('"');          // escaped quote
                        } else {
                            inQuotes = false;           // closing quote
                            if (next != -1) in.unread(next);
                        }
                    } else {
                        field.append((char) c);
                    }
                } else if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(field.toString());
                    field.setLength(0);
                } else if (c == '\n' || c == '\r') {
                    if (c == '\r') {                    // swallow the \n of a \r\n
                        int next = in.read();
                        if (next != '\n' && next != -1) in.unread(next);
                    }
                    break;
                } else {
                    field.append((char) c);
                }
            }
            fields.add(field.toString());
            return fields;
        }

        private static void skipBom(PushbackReader in) throws IOException {
            int c = in.read();
            if (c != -1 && c != '﻿') in.unread(c);
        }
    }

    /** Lets a reader consume a zip entry without closing the whole zip. */
    private static final class NonClosingInputStream extends FilterInputStream {
        NonClosingInputStream(InputStream in) { super(in); }
        @Override public void close() { /* keep the zip open */ }
    }
}
