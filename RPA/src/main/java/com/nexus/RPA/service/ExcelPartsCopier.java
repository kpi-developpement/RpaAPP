package com.nexus.RPA.service;

import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * Copies a big Excel sheet through the clipboard a few thousand rows at a time, into one file.
 *
 * Every part starts on the last row of the part before. If that row is not the same, something
 * was lost and the copy stops; if a part comes back shorter than asked, the next one goes on
 * from where it ended. The sheet is finished when a part holds nothing but that row.
 */
@Component
public class ExcelPartsCopier {

    static final int EXCEL_MAX_ROWS = 1_048_576;
    private static final int ATTEMPTS = 2;

    private final RobotActionExecutor robot;
    private final RpaContextManager context;

    public ExcelPartsCopier(RobotActionExecutor robot, RpaContextManager context) {
        this.robot = robot;
        this.context = context;
    }

    /** @return rows written, header included; -1 when the run was stopped */
    public int copy(String destination, int rowsPerPart, boolean stopOnHashes, BooleanSupplier keepGoing, IntConsumer progress) throws IOException {
        Path target = new File(destination).toPath().toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path partial = target.resolveSibling(target.getFileName() + ".part");
        try {
            int rows = copyTo(partial, Math.max(2, rowsPerPart), stopOnHashes, keepGoing, progress);
            if (rows < 0) return -1;
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
            context.setLastSavedFilePath(target.toString());
            return rows;
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    private int copyTo(Path file, int rowsPerPart, boolean stopOnHashes, BooleanSupplier keepGoing, IntConsumer progress) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            List<String> last = null;
            int lastRow = 0;
            int columns = 0;
            while (true) {
                int from = Math.max(1, lastRow);
                int to = Math.min(EXCEL_MAX_ROWS, from + rowsPerPart - 1);
                List<List<String>> part = readPart(from, to, last, keepGoing);
                if (part == null) return -1;
                if (last == null) columns = filled(part.get(0));

                List<List<String>> fresh = last == null ? part : part.subList(1, part.size());
                if (fresh.isEmpty()) {
                    if (lastRow < 2) throw new IllegalStateException("only one row came back from Excel, is the sheet open and in front?");
                    return lastRow;
                }
                for (List<String> row : fresh) {
                    lastRow++;
                    if (stopOnHashes && row.stream().anyMatch(c -> c.matches("#{3,}"))) {
                        throw new IllegalStateException("row " + lastRow + " shows #### because a column is too narrow: widen the columns before copying");
                    }
                    out.write(toCsv(row.subList(0, Math.max(Math.min(columns, row.size()), filled(row)))));
                    out.write('\n');
                }
                last = part.get(part.size() - 1);
                progress.accept(lastRow);
                if (lastRow >= EXCEL_MAX_ROWS) {
                    throw new IllegalStateException("the sheet reaches Excel's limit of " + EXCEL_MAX_ROWS + " rows, the rest of the file is missing in Excel");
                }
            }
        }
    }

    /** @return the rows of this part without blank ones at the end, or null when the run was stopped */
    private List<List<String>> readPart(int from, int to, List<String> expectedFirst, BooleanSupplier keepGoing) {
        String reference = from + ":" + to;
        List<List<List<String>>> read = new ArrayList<>(1);
        // Citrix can push the previous part again: only accept text that starts on the right row
        Predicate<String> isThisPart = text -> {
            List<List<String>> rows = parse(text);
            while (!rows.isEmpty() && filled(rows.get(rows.size() - 1)) == 0) rows.remove(rows.size() - 1);
            if (rows.isEmpty() || (expectedFirst != null && !rows.get(0).equals(expectedFirst))) return false;
            read.add(rows);
            return true;
        };
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            if (!keepGoing.getAsBoolean()) return null;
            if (!context.clearClipboard()) throw new IllegalStateException("the clipboard is locked by another program");
            robot.copyExcelRows(reference, keepGoing);
            if (context.awaitClipboard(isThisPart, 60, keepGoing)) {
                List<List<String>> rows = read.get(0);
                // The "Go to" box did not open in time and the reference was typed into a cell
                if (rows.stream().anyMatch(r -> r.contains(reference))) {
                    throw new IllegalStateException("Excel did not open its \"Go to\" box, the copy is not reliable");
                }
                return rows;
            }
        }
        if (!keepGoing.getAsBoolean()) return null;
        throw new IllegalStateException(expectedFirst == null
                ? "nothing was copied from Excel, is the sheet open and in front?"
                : "rows " + reference + " did not follow the previous ones, nothing was saved");
    }

    private static int filled(List<String> row) {
        int n = row.size();
        while (n > 0 && row.get(n - 1).isEmpty()) n--;
        return n;
    }

    static String toCsv(List<String> row) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < row.size(); i++) {
            if (i > 0) line.append(';');
            String c = row.get(i);
            boolean quote = c.indexOf(';') >= 0 || c.indexOf('"') >= 0 || c.indexOf('\n') >= 0;
            line.append(quote ? "\"" + c.replace("\"", "\"\"") + "\"" : c);
        }
        return line.toString();
    }

    /** Reads the text Excel puts in the clipboard: tabs between cells, quotes only around cells holding a line break or a tab. */
    static List<List<String>> parse(String text) {
        String t = text.replace("\r\n", "\n").replace('\r', '\n');
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        int i = 0, n = t.length();
        while (i < n) {
            int end = i;
            String cell = null;
            if (t.charAt(i) == '"') {
                int close = closingQuote(t, i + 1);
                if (close > 0 && (close + 1 == n || t.charAt(close + 1) == '\t' || t.charAt(close + 1) == '\n')) {
                    String inside = t.substring(i + 1, close);
                    if (inside.indexOf('\n') >= 0 || inside.indexOf('\t') >= 0) {
                        cell = inside.replace("\"\"", "\"");
                        end = close + 1;
                    }
                }
            }
            if (cell == null) {
                while (end < n && t.charAt(end) != '\t' && t.charAt(end) != '\n') end++;
                cell = t.substring(i, end);
            }
            row.add(cell);
            if (end < n && t.charAt(end) == '\t') {
                i = end + 1;
                if (i == n) row.add("");
            } else {
                rows.add(row);
                row = new ArrayList<>();
                i = end + 1;
            }
        }
        if (!row.isEmpty()) rows.add(row);
        return rows;
    }

    private static int closingQuote(String t, int from) {
        for (int i = t.indexOf('"', from); i >= 0; i = t.indexOf('"', i + 1)) {
            if (i + 1 < t.length() && t.charAt(i + 1) == '"') i++;
            else return i;
        }
        return -1;
    }
}
