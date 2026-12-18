package org.sgaa.common.csv;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 生成 Excel 能直接打开的 CSV（docs/spec/SPEC.md 4.4 节“名单导出”）。移植自原型 csvCell 与 exportRosterCsv：
 * <ul>
 *   <li>文件以 UTF-8 BOM 开头，Excel 打开中文不乱码；行之间用 CRLF。</li>
 *   <li>以 = + - @、制表符或换行符开头的单元格前加单引号，防止被 Excel 当作公式执行。</li>
 *   <li>含逗号、双引号或换行的单元格用双引号包裹，内部双引号写两遍。</li>
 * </ul>
 */
public final class CsvWriter {

    public static final String BOM = "﻿";
    public static final String LINE_SEPARATOR = "\r\n";

    private static final Pattern FORMULA_START = Pattern.compile("^[=+\\-@\t\r\n]");
    private static final Pattern NEEDS_QUOTE = Pattern.compile("[\",\r\n]");

    private CsvWriter() {
    }

    /** 单元格转义；null 输出为空。 */
    public static String cell(Object value) {
        String s = value == null ? "" : String.valueOf(value);
        if (FORMULA_START.matcher(s).find()) {
            s = "'" + s;
        }
        if (NEEDS_QUOTE.matcher(s).find()) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    /** 一行。 */
    public static String row(List<?> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(cell(cells.get(i)));
        }
        return sb.toString();
    }

    /** 带 BOM 的完整文件内容，末尾不加换行（与原型一致）。 */
    public static String document(List<String> header, List<? extends List<?>> rows) {
        StringBuilder sb = new StringBuilder(BOM).append(row(header));
        for (List<?> r : rows) {
            sb.append(LINE_SEPARATOR).append(row(r));
        }
        return sb.toString();
    }
}
