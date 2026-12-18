package org.sgaa.common.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void cellEscaping() {
        assertEquals("", CsvWriter.cell(null));
        assertEquals("张三", CsvWriter.cell("张三"));
        assertEquals("3", CsvWriter.cell(3));
        assertEquals("\"a,b\"", CsvWriter.cell("a,b"));
        assertEquals("\"说\"\"你好\"\"\"", CsvWriter.cell("说\"你好\""));
        assertEquals("\"第一行\r\n第二行\"", CsvWriter.cell("第一行\r\n第二行"));
        assertEquals("'=SUM(A1:A2)", CsvWriter.cell("=SUM(A1:A2)"), "防公式注入");
        assertEquals("'-1", CsvWriter.cell("-1"));
        assertEquals("\"'=1,2\"", CsvWriter.cell("=1,2"));
    }

    @Test
    void documentHasBomAndCrlf() {
        String csv = CsvWriter.document(List.of("姓名", "人数"), List.of(List.of("张三", 2), List.of("李四", 1)));
        assertEquals("﻿姓名,人数\r\n张三,2\r\n李四,1", csv);
    }

    /** 原型 Property 7：CSV 单元格转义往返。转义后再按 RFC 4180 解析，得到的内容与原文一致（公式前缀除外）。 */
    @Test
    void roundTripProperty() {
        String alphabet = "ab张,\"\r\n\t =+-@ 1";
        Random random = new Random(7L);
        for (int i = 0; i < 1000; i++) {
            List<String> cells = new ArrayList<>();
            int count = 1 + random.nextInt(5);
            for (int c = 0; c < count; c++) {
                StringBuilder s = new StringBuilder();
                int len = random.nextInt(8);
                for (int k = 0; k < len; k++) {
                    s.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                cells.add(s.toString());
            }
            List<String> parsed = parseRow(CsvWriter.row(cells));
            assertEquals(cells.size(), parsed.size(), "列数不变：" + cells);
            for (int c = 0; c < cells.size(); c++) {
                String original = cells.get(c);
                boolean formula = !original.isEmpty() && "=+-@\t\r\n".indexOf(original.charAt(0)) >= 0;
                assertEquals(formula ? "'" + original : original, parsed.get(c));
            }
        }
    }

    @Test
    void formulaPrefixOnlyAtStart() {
        assertEquals("a=b", CsvWriter.cell("a=b"));
        assertTrue(CsvWriter.cell("@张三").startsWith("'@"));
        for (String prefix : List.of("=", "+", "-", "@", "\t", "\r", "\n")) {
            String text = prefix + "带,\"引号\"\r\n换行";
            assertEquals(List.of("'" + text, "下一列"), parseRow(CsvWriter.row(List.of(text, "下一列"))));
        }
    }

    /** 测试用的最小 RFC 4180 单行解析器（字段内可含换行）。 */
    private static List<String> parseRow(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        while (i < line.length()) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i += 2;
                        continue;
                    }
                    quoted = false;
                } else {
                    cur.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
            i++;
        }
        out.add(cur.toString());
        return out;
    }
}
