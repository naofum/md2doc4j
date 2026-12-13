/*
 * Copyright 2026 Naofumi Fukue
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.naofum.md2doc4j.internal;

import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.xmlbeans.XmlCursor;
import org.jsoup.nodes.Element;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblBorders;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblLook;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblWidth;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STJcTable;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTblWidth;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTML の {@code <table>} を Word の表にする。
 *
 * <ul>
 *   <li>{@code thead} / {@code tbody} / {@code tfoot} / {@code tr} / {@code th} / {@code td}、{@code caption}（表の前の段落）</li>
 *   <li>{@code colspan}（gridSpan）・{@code rowspan}（vMerge。{@code 0} は行グループの最後まで）</li>
 *   <li>セルの中のブロック（段落・リスト・pre・画像・入れ子の表）。{@code th} は太字</li>
 *   <li>{@code align} / {@code valign} / {@code width} / {@code bgcolor}、同じ意味の CSS（{@code text-align} など）、
 *       {@code border="0"}（罫線なし）</li>
 * </ul>
 * <p>スタイルは Markdown の表と同じ（設定ファイルの {@code styles.table} / {@code tableText}）。
 * 列幅は width の指定を優先し、残りを文字の幅に比例させる。width のない表は本文（セル）の幅いっぱいにする。</p>
 */
final class HtmlTableRenderer {

    /** セルの左右の余白（twip）。内蔵の表スタイルと同じ。 */
    static final int CELL_MARGIN = 108;
    /** Word の表の列数の上限 */
    private static final int MAX_COLUMNS = 63;
    private static final int MAX_SPAN = 1000;
    private static final int TWIPS_PER_PX = 15;
    private static final Pattern LENGTH = Pattern.compile("(?i)^\\s*(\\d+(?:\\.\\d+)?)\\s*(px|%|pt|em)?\\s*$");
    private static final Pattern HEX = Pattern.compile("^#?([0-9a-fA-F]{6}|[0-9a-fA-F]{3})$");
    private static final Pattern RGB = Pattern.compile("(?i)^rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*(?:,[^)]*)?\\)$");
    private static final Map<String, String> NAMED_COLORS = Map.ofEntries(
            Map.entry("white", "FFFFFF"), Map.entry("black", "000000"), Map.entry("red", "FF0000"),
            Map.entry("green", "008000"), Map.entry("blue", "0000FF"), Map.entry("yellow", "FFFF00"),
            Map.entry("orange", "FFA500"), Map.entry("purple", "800080"), Map.entry("gray", "808080"),
            Map.entry("grey", "808080"), Map.entry("silver", "C0C0C0"), Map.entry("navy", "000080"),
            Map.entry("teal", "008080"), Map.entry("maroon", "800000"), Map.entry("olive", "808000"),
            Map.entry("lime", "00FF00"), Map.entry("aqua", "00FFFF"), Map.entry("fuchsia", "FF00FF"),
            Map.entry("lightgray", "D3D3D3"), Map.entry("lightgrey", "D3D3D3"), Map.entry("gainsboro", "DCDCDC"),
            Map.entry("whitesmoke", "F5F5F5"), Map.entry("lightyellow", "FFFFE0"), Map.entry("lightblue", "ADD8E6"),
            Map.entry("lightgreen", "90EE90"), Map.entry("pink", "FFC0CB"));

    private final DocxRenderer renderer;
    private final CellRenderer cellRenderer;

    /** セルの中身を出力する（HtmlBlockRenderer）。 */
    interface CellRenderer {
        void render(Element cell, XWPFTableCell target, int width, ParagraphAlignment alignment, boolean header);

        /** 列幅の計算に使うセルの文字（セルの中の Markdown の文字も含める）。 */
        default String text(Element cell) {
            return cell.text();
        }
    }

    HtmlTableRenderer(DocxRenderer renderer, CellRenderer cellRenderer) {
        this.renderer = renderer;
        this.cellRenderer = cellRenderer;
    }

    /** 表のセル（行・列の開始位置と結合の大きさ）。 */
    private static final class Cell {
        final Element element;
        final int row;
        final int col;
        final int colspan;
        final int rowspan;

        Cell(Element element, int row, int col, int colspan, int rowspan) {
            this.element = element;
            this.row = row;
            this.col = col;
            this.colspan = colspan;
            this.rowspan = rowspan;
        }
    }

    private record Row(Element element, boolean head, int section) {
    }

    /**
     * @param container 入れ子にする場合のセル（本文なら {@code null}）
     */
    void render(Element table, XWPFTableCell container) {
        List<Row> rows = new ArrayList<>();
        List<Row> footer = new ArrayList<>();
        Element caption = null;
        int section = 0;
        for (Element child : table.children()) {
            switch (child.normalName()) {
                case "caption" -> caption = child;
                case "thead" -> addRows(child, true, ++section, rows);
                case "tbody" -> addRows(child, false, ++section, rows);
                case "tfoot" -> addRows(child, false, ++section, footer);
                case "tr" -> rows.add(new Row(child, false, 0));
                default -> {
                    // colgroup など
                }
            }
        }
        rows.addAll(footer);

        Cell[][] grid = layout(rows);
        int columns = grid.length == 0 ? 0 : grid[0].length;
        if (rows.isEmpty() || columns == 0) {
            if (caption != null) {
                writeCaption(caption);
            }
            return;
        }
        if (columns > MAX_COLUMNS) {
            renderer.warn("HTML table has " + columns + " columns; Word supports up to " + MAX_COLUMNS
                    + " (extra columns are dropped)");
            columns = MAX_COLUMNS;
        }

        Map<String, String> tableStyle = css(table);
        int available = renderer.availableWidth();
        Integer declared = length(first(table.attr("width"), tableStyle.get("width")), available);
        int[] widths = columnWidths(grid, columns, declared != null ? Math.min(declared, available * 4) : available,
                declared == null, available, cellRenderer);
        int total = 0;
        for (int w : widths) {
            total += w;
        }

        if (caption != null) {
            writeCaption(caption);
        }
        XWPFTable word = renderer.newTable(container);
        while (word.getNumberOfRows() > 0) {
            word.removeRow(0);
        }
        CTTblPr tblPr = word.getCTTbl().getTblPr() != null ? word.getCTTbl().getTblPr() : word.getCTTbl().addNewTblPr();
        if (tblPr.isSetTblBorders()) {
            // 罫線は表スタイルに任せる
            tblPr.unsetTblBorders();
        }
        word.setStyleID(renderer.styles().resolve(StyleResolver.TABLE_GRID));
        CTTblWidth tblW = tblPr.isSetTblW() ? tblPr.getTblW() : tblPr.addNewTblW();
        tblW.setType(STTblWidth.DXA);
        tblW.setW(BigInteger.valueOf(total));
        boolean headerRow = isHeader(rows.get(0));
        CTTblLook look = tblPr.isSetTblLook() ? tblPr.getTblLook() : tblPr.addNewTblLook();
        look.setFirstRow(headerRow);
        look.setLastRow(false);
        look.setFirstColumn(false);
        look.setLastColumn(false);
        look.setNoHBand(true);
        look.setNoVBand(true);
        if (noBorder(table, tableStyle)) {
            removeBorders(tblPr);
        }
        String tableAlign = first(table.attr("align"), tableStyle.get("margin")).toLowerCase(Locale.ROOT);
        if (tableAlign.equals("center") || tableAlign.contains("auto")) {
            (tblPr.isSetJc() ? tblPr.getJc() : tblPr.addNewJc()).setVal(STJcTable.CENTER);
        } else if (tableAlign.equals("right")) {
            (tblPr.isSetJc() ? tblPr.getJc() : tblPr.addNewJc()).setVal(STJcTable.END);
        }
        CTTblGrid tblGrid = word.getCTTbl().getTblGrid() != null ? word.getCTTbl().getTblGrid()
                : word.getCTTbl().addNewTblGrid();
        while (tblGrid.sizeOfGridColArray() > 0) {
            tblGrid.removeGridCol(0);
        }
        for (int w : widths) {
            tblGrid.addNewGridCol().setW(BigInteger.valueOf(w));
        }

        String tableColor = color(first(table.attr("bgcolor"), background(tableStyle)));
        for (int r = 0; r < rows.size(); r++) {
            Row row = rows.get(r);
            XWPFTableRow wordRow = word.insertNewTableRow(r);
            if (row.head() || (r == 0 && headerRow)) {
                wordRow.setRepeatHeader(true);
            }
            Map<String, String> rowStyle = css(row.element());
            String rowColor = color(first(row.element().attr("bgcolor"), background(rowStyle)));
            for (int c = 0; c < columns; ) {
                Cell cell = grid[r][c];
                XWPFTableCell wordCell = wordRow.addNewTableCell();
                if (cell == null || cell.col != c) {
                    // 空のマス（セルの数が足りない行）、またはセルの結合が重なったマス
                    wordCell.setWidth(String.valueOf(widths[c]));
                    emptyParagraph(wordCell);
                    c++;
                    continue;
                }
                int span = Math.min(cell.colspan, columns - c);
                int width = 0;
                for (int i = c; i < c + span; i++) {
                    width += widths[i];
                }
                wordCell.setWidth(String.valueOf(width));
                CTTcPr tcPr = wordCell.getCTTc().isSetTcPr() ? wordCell.getCTTc().getTcPr()
                        : wordCell.getCTTc().addNewTcPr();
                if (span > 1) {
                    tcPr.addNewGridSpan().setVal(BigInteger.valueOf(span));
                }
                Map<String, String> cellStyle = css(cell.element);
                if (cell.rowspan > 1) {
                    tcPr.addNewVMerge().setVal(cell.row == r ? STMerge.RESTART : STMerge.CONTINUE);
                }
                String fill = color(first(cell.element.attr("bgcolor"), background(cellStyle)));
                if (fill == null) {
                    fill = rowColor != null ? rowColor : tableColor;
                }
                if (fill != null) {
                    wordCell.setColor(fill);
                }
                wordCell.setVerticalAlignment(verticalAlignment(
                        first(cell.element.attr("valign"), cellStyle.get("vertical-align"),
                                row.element().attr("valign"), rowStyle.get("vertical-align"))));
                if (cell.row == r) {
                    ParagraphAlignment alignment = HtmlBlockRenderer.alignment(
                            first(cell.element.attr("align"), cellStyle.get("text-align"),
                                    row.element().attr("align"), rowStyle.get("text-align")));
                    cellRenderer.render(cell.element, wordCell, width, alignment, cell.element.normalName().equals("th"));
                    finishCell(wordCell);
                } else {
                    // rowspan で結合されたセルの続き
                    emptyParagraph(wordCell);
                }
                c += span;
            }
            if (wordRow.isRepeatHeader()) {
                // 見出し行だけがページの末尾に残らないよう、次の行と同じページに置く
                for (XWPFTableCell cell : wordRow.getTableCells()) {
                    cell.getParagraphs().forEach(p -> p.setKeepNext(true));
                }
            }
        }
    }

    private static void addRows(Element group, boolean head, int section, List<Row> rows) {
        for (Element tr : group.children()) {
            if (tr.normalName().equals("tr")) {
                rows.add(new Row(tr, head, section));
            }
        }
    }

    /**
     * セルを格子に配置する（HTML の表の配置規則）。各マスには、そのマスを占めるセルが入る。
     */
    private static Cell[][] layout(List<Row> rows) {
        List<Map<Integer, Cell>> occupied = new ArrayList<>();
        for (int r = 0; r < rows.size(); r++) {
            occupied.add(new LinkedHashMap<>());
        }
        int columns = 0;
        for (int r = 0; r < rows.size(); r++) {
            Row row = rows.get(r);
            int sectionEnd = r;
            while (sectionEnd + 1 < rows.size() && rows.get(sectionEnd + 1).section() == row.section()) {
                sectionEnd++;
            }
            int col = 0;
            for (Element td : row.element().children()) {
                String name = td.normalName();
                if (!name.equals("td") && !name.equals("th")) {
                    continue;
                }
                while (occupied.get(r).containsKey(col)) {
                    col++;
                }
                int colspan = span(td.attr("colspan"), 1);
                int rowspan = span(td.attr("rowspan"), 1);
                if (td.hasAttr("rowspan") && td.attr("rowspan").strip().equals("0")) {
                    rowspan = sectionEnd - r + 1;
                }
                rowspan = Math.max(1, Math.min(rowspan, sectionEnd - r + 1));
                Cell cell = new Cell(td, r, col, colspan, rowspan);
                for (int i = r; i < r + rowspan; i++) {
                    for (int j = col; j < col + colspan; j++) {
                        occupied.get(i).putIfAbsent(j, cell);
                    }
                }
                col += colspan;
                columns = Math.max(columns, col);
            }
        }
        for (Map<Integer, Cell> row : occupied) {
            for (int c : row.keySet()) {
                columns = Math.max(columns, c + 1);
            }
        }
        Cell[][] grid = new Cell[rows.size()][columns];
        for (int r = 0; r < rows.size(); r++) {
            for (Map.Entry<Integer, Cell> e : occupied.get(r).entrySet()) {
                grid[r][e.getKey()] = e.getValue();
            }
        }
        return grid;
    }

    private static int span(String value, int defaultValue) {
        try {
            int n = Integer.parseInt(value.strip());
            return n < 1 ? defaultValue : Math.min(n, MAX_SPAN);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 列幅（twip）。width を指定したセル（結合なし）の列はその幅、残りは文字の幅に比例させる。
     *
     * @param target       表の幅（twip）
     * @param fitToContent 表の幅の指定がない（すべての列に幅の指定があれば、その合計を表の幅にする）
     */
    private static int[] columnWidths(Cell[][] grid, int columns, int target, boolean fitToContent, int available,
                                      CellRenderer cellRenderer) {
        Integer[] fixed = new Integer[columns];
        double[] weight = new double[columns];
        for (Cell[] row : grid) {
            for (int c = 0; c < columns; c++) {
                Cell cell = row[c];
                if (cell == null || cell.col != c || cell.colspan != 1 || cell.row != indexOfRow(grid, row)) {
                    continue;
                }
                Map<String, String> style = css(cell.element);
                Integer w = length(first(cell.element.attr("width"), style.get("width")), target);
                if (w != null) {
                    fixed[c] = Math.max(fixed[c] == null ? 0 : fixed[c], w);
                }
                weight[c] = Math.max(weight[c], textWeight(cellRenderer.text(cell.element)));
            }
        }
        int fixedTotal = 0;
        boolean allFixed = true;
        for (int c = 0; c < columns; c++) {
            if (fixed[c] != null) {
                fixedTotal += fixed[c];
            } else {
                allFixed = false;
            }
        }
        if (fitToContent && allFixed && fixedTotal > 0) {
            target = Math.min(fixedTotal, available);
        }
        if (fixedTotal > target * 0.9 && !allFixed) {
            // 幅の指定の合計が大きすぎる場合は、指定のない列の分を残して縮める
            double scale = target * 0.9 / fixedTotal;
            for (int c = 0; c < columns; c++) {
                if (fixed[c] != null) {
                    fixed[c] = (int) Math.round(fixed[c] * scale);
                }
            }
            fixedTotal = (int) Math.round(target * 0.9);
        }
        int[] widths = new int[columns];
        if (allFixed) {
            double scale = fixedTotal > 0 ? (double) target / fixedTotal : 1;
            for (int c = 0; c < columns; c++) {
                widths[c] = Math.max(1, (int) Math.round(fixed[c] * scale));
            }
            return widths;
        }
        double totalWeight = 0;
        for (int c = 0; c < columns; c++) {
            if (fixed[c] == null) {
                weight[c] = Math.max(4, Math.min(60, weight[c])) + 2;
                totalWeight += weight[c];
            }
        }
        int rest = Math.max(columns * 200, target - fixedTotal);
        for (int c = 0; c < columns; c++) {
            widths[c] = fixed[c] != null ? fixed[c] : (int) Math.round(rest * weight[c] / totalWeight);
        }
        return widths;
    }

    private static int indexOfRow(Cell[][] grid, Cell[] row) {
        for (int r = 0; r < grid.length; r++) {
            if (grid[r] == row) {
                return r;
            }
        }
        return -1;
    }

    private static double textWeight(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            width += DocxRenderer.isWide(cp) ? 2 : 1;
            i += Character.charCount(cp);
        }
        return width;
    }

    private void writeCaption(Element caption) {
        XWPFParagraph p = renderer.newBlock(StyleResolver.CAPTION);
        p.setKeepNext(true);
        XWPFParagraph saved = renderer.currentParagraph();
        renderer.setCurrentParagraph(p);
        renderer.addText(caption.text().strip());
        renderer.setCurrentParagraph(saved);
    }

    private void emptyParagraph(XWPFTableCell cell) {
        cell.getParagraphs().get(0).setStyle(renderer.styles().resolve(StyleResolver.TABLE_TEXT));
    }

    /**
     * 最初の段落にスタイルを付け、セルが表で始まる場合は先頭の空の段落を取り除き、表で終わる場合は段落を足す（Word の規則）。
     */
    private void finishCell(XWPFTableCell cell) {
        String tableText = renderer.styles().resolve(StyleResolver.TABLE_TEXT);
        if (!cell.getParagraphs().isEmpty() && cell.getParagraphs().get(0).getStyle() == null) {
            cell.getParagraphs().get(0).setStyle(tableText);
        }
        boolean startsWithEmptyThenTable = false;
        boolean endsWithTable;
        try (XmlCursor cursor = cell.getCTTc().newCursor()) {
            if (cursor.toFirstChild()) {
                if (cursor.getName().getLocalPart().equals("tcPr")) {
                    cursor.toNextSibling();
                }
                if (cursor.getName().getLocalPart().equals("p") && cell.getParagraphs().get(0).getRuns().isEmpty()
                        && cursor.toNextSibling() && cursor.getName().getLocalPart().equals("tbl")) {
                    startsWithEmptyThenTable = true;
                }
            }
        }
        if (startsWithEmptyThenTable) {
            cell.removeParagraph(0);
        }
        try (XmlCursor cursor = cell.getCTTc().newCursor()) {
            endsWithTable = cursor.toLastChild() && cursor.getName().getLocalPart().equals("tbl");
        }
        if (endsWithTable) {
            XWPFParagraph p = cell.addParagraph();
            p.setStyle(tableText);
            p.setSpacingAfter(0);
        }
    }

    private static boolean isHeader(Row row) {
        if (row.head()) {
            return true;
        }
        boolean any = false;
        for (Element td : row.element().children()) {
            if (td.normalName().equals("td")) {
                return false;
            }
            any |= td.normalName().equals("th");
        }
        return any;
    }

    private static boolean noBorder(Element table, Map<String, String> style) {
        String border = table.attr("border").strip();
        String css = style.getOrDefault("border", "").toLowerCase(Locale.ROOT);
        return border.equals("0") || css.equals("0") || css.startsWith("none") || css.startsWith("0 ");
    }

    private static void removeBorders(CTTblPr tblPr) {
        CTTblBorders borders = tblPr.addNewTblBorders();
        for (Function<CTTblBorders, CTBorder> side : List.<Function<CTTblBorders, CTBorder>>of(
                CTTblBorders::addNewTop, CTTblBorders::addNewLeft, CTTblBorders::addNewBottom,
                CTTblBorders::addNewRight, CTTblBorders::addNewInsideH, CTTblBorders::addNewInsideV)) {
            side.apply(borders).setVal(STBorder.NONE);
        }
    }

    private static XWPFTableCell.XWPFVertAlign verticalAlignment(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "top" -> XWPFTableCell.XWPFVertAlign.TOP;
            case "bottom" -> XWPFTableCell.XWPFVertAlign.BOTTOM;
            default -> XWPFTableCell.XWPFVertAlign.CENTER;
        };
    }

    /** style 属性の宣言（小文字のプロパティ名 → 値）。 */
    static Map<String, String> css(Element e) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String declaration : e.attr("style").split(";")) {
            int colon = declaration.indexOf(':');
            if (colon > 0) {
                result.put(declaration.substring(0, colon).strip().toLowerCase(Locale.ROOT),
                        declaration.substring(colon + 1).replace("!important", "").strip());
            }
        }
        return result;
    }

    private static String background(Map<String, String> style) {
        String value = first(style.get("background-color"), style.get("background"));
        if (value.isEmpty()) {
            return null;
        }
        // background の場合は色以外の値（画像など）が続くことがあるため、色として読める部分を探す
        if (color(value) != null) {
            return value;
        }
        Matcher rgb = Pattern.compile("(?i)rgba?\\([^)]*\\)").matcher(value);
        return rgb.find() ? rgb.group() : value.split("\\s+")[0];
    }

    /**
     * 長さ（px・pt・em・%）を twip にする。
     *
     * @param base % の基準（twip）
     * @return 解釈できなければ {@code null}
     */
    static Integer length(String value, int base) {
        if (value == null || value.isBlank()) {
            return null;
        }
        Matcher m = LENGTH.matcher(value);
        if (!m.matches()) {
            return null;
        }
        double v = Double.parseDouble(m.group(1));
        String unit = m.group(2) == null ? "px" : m.group(2).toLowerCase(Locale.ROOT);
        double twips = switch (unit) {
            case "%" -> base * Math.min(v, 100) / 100;
            case "pt" -> v * 20;
            case "em" -> v * 16 * TWIPS_PER_PX;
            default -> v * TWIPS_PER_PX;
        };
        return twips < 1 ? null : (int) Math.round(twips);
    }

    /** 色（#rgb・#rrggbb・rgb()・名前）を 16 進 6 桁にする。解釈できなければ {@code null}。 */
    static String color(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        Matcher hex = HEX.matcher(v);
        if (hex.matches()) {
            String h = hex.group(1);
            if (h.length() == 3) {
                h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            }
            return h.toUpperCase(Locale.ROOT);
        }
        Matcher rgb = RGB.matcher(v);
        if (rgb.matches()) {
            return String.format("%02X%02X%02X", clamp(rgb.group(1)), clamp(rgb.group(2)), clamp(rgb.group(3)));
        }
        return NAMED_COLORS.get(v.toLowerCase(Locale.ROOT));
    }

    private static int clamp(String n) {
        return Math.max(0, Math.min(255, Integer.parseInt(n)));
    }

    private static String first(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.strip();
            }
        }
        return "";
    }
}
