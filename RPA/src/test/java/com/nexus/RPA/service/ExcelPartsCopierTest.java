package com.nexus.RPA.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class ExcelPartsCopierTest {

    @TempDir
    Path dir;

    /** Stands for Excel and the Citrix clipboard: answers with the rows that were asked for. */
    private static class FakeExcel extends RpaContextManager {
        final List<String> sheet = new ArrayList<>();
        final List<String> asked = new ArrayList<>();
        int transferLimit = 1_000_000;
        int shiftFromCall = Integer.MAX_VALUE;
        String clipboard = "";

        final RobotActionExecutor robot = new RobotActionExecutor(this, null) {
            @Override
            public void copyExcelRows(String reference, BooleanSupplier keepGoing) {
                asked.add(reference);
                String[] r = reference.split(":");
                int from = Integer.parseInt(r[0]) - 1 + (asked.size() >= shiftFromCall ? 1 : 0);
                int to = Math.min(Integer.parseInt(r[1]), sheet.size());
                StringBuilder text = new StringBuilder();
                for (int i = from; i < Math.min(to, from + transferLimit); i++) text.append(sheet.get(i)).append("\r\n");
                clipboard = text + "\t\r\n"; // a blank row after the data
            }
        };

        @Override public boolean clearClipboard() { clipboard = ""; return true; }
        @Override public boolean awaitClipboard(Predicate<String> accepted, int seconds, BooleanSupplier keepGoing) {
            return !clipboard.isEmpty() && accepted.test(clipboard);
        }
    }

    private int copy(FakeExcel excel, int rows) throws Exception {
        return new ExcelPartsCopier(excel.robot, excel).copy(dir.resolve("out.csv").toString(), rows, true, () -> true, n -> {});
    }

    private static FakeExcel excelWith(int rows) {
        FakeExcel excel = new FakeExcel();
        excel.sheet.add("id\tname\tempty");
        for (int i = 1; i < rows; i++) excel.sheet.add(i + "\tn" + i + "\t");
        return excel;
    }

    private void assertComplete(int rows) throws Exception {
        List<String> lines = Files.readAllLines(dir.resolve("out.csv"));
        assertEquals(rows, lines.size());
        assertEquals("id;name;empty", lines.get(0));
        for (int i = 1; i < rows; i++) assertEquals(i + ";n" + i + ";", lines.get(i));
    }

    @Test
    void joinsPartsWithoutLosingOrRepeatingARow() throws Exception {
        for (int rows : new int[]{2, 9, 10, 11, 19, 20, 57}) {
            assertEquals(rows, copy(excelWith(rows), 10));
            assertComplete(rows);
        }
    }

    @Test
    void goesOnFromWhereAShortenedTransferEnded() throws Exception {
        FakeExcel excel = excelWith(57);
        excel.transferLimit = 7;
        assertEquals(57, copy(excel, 20));
        assertComplete(57);
    }

    @Test
    void keepsTheOldFileWhenRowsAreMissing() throws Exception {
        Files.writeString(dir.resolve("out.csv"), "old");
        FakeExcel excel = excelWith(57);
        excel.shiftFromCall = 3;
        assertTrue(assertThrows(IllegalStateException.class, () -> copy(excel, 10)).getMessage().contains("did not follow"));
        assertEquals("old", Files.readString(dir.resolve("out.csv")));
        assertFalse(Files.exists(dir.resolve("out.csv.part")));
    }

    @Test
    void refusesNarrowColumns() {
        FakeExcel excel = excelWith(30);
        excel.sheet.set(15, "15\t########\t");
        assertTrue(assertThrows(IllegalStateException.class, () -> copy(excel, 10)).getMessage().contains("row 16"));
    }

    @Test
    void readsAndWritesSpecialCells() {
        assertEquals(List.of(List.of("a", "line1\nline \"2\"", "\"raw\" text", ""), List.of("5\" pipe", "x;y")),
                ExcelPartsCopier.parse("a\t\"line1\nline \"\"2\"\"\"\t\"raw\" text\t\r\n5\" pipe\tx;y\r\n"));
        assertEquals("a;\"x;y\";\"5\"\" pipe\";", ExcelPartsCopier.toCsv(List.of("a", "x;y", "5\" pipe", "")));
    }
}
