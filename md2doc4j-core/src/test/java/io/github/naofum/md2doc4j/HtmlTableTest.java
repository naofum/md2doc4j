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
package io.github.naofum.md2doc4j;

import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STJcTable;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMerge;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTML の {@code <table>}。
 */
class HtmlTableTest {

    @Test
    void basicTableWithHeaderAndInlineFormatting() throws Exception {
        String html = """
                <table>
                  <thead><tr><th>名前</th><th>説明</th></tr></thead>
                  <tbody>
                    <tr><td><b>core</b></td><td>変換の<a href="https://example.com">本体</a><br>2 行目</td></tr>
                    <tr><td><code>cli</code></td><td>コマンド</td></tr>
                  </tbody>
                </table>
                """;

        try (XWPFDocument doc = convert(html)) {
            XWPFTable table = doc.getTables().get(0);
            assertThat(table.getStyleID()).isEqualTo("TableGrid");
            assertThat(table.getNumberOfRows()).isEqualTo(3);
            assertThat(table.getRow(0).isRepeatHeader()).isTrue();
            // 見出し行は次の行と同じページに置く
            assertThat(table.getRow(0).getCell(0).getParagraphs().get(0).getCTP().getPPr().isSetKeepNext()).isTrue();
            assertThat(isOn(table.getCTTbl().getTblPr().getTblLook().getFirstRow())).isTrue();
            assertThat(cellText(table, 0)).containsExactly("名前", "説明");
            assertThat(table.getRow(0).getCell(0).getParagraphs().get(0).getRuns().get(0).isBold()).isTrue();
            XWPFTableCell description = table.getRow(1).getCell(1);
            assertThat(description.getParagraphs().get(0).getStyle()).isEqualTo("TableText");
            assertThat(description.getText()).isEqualTo("変換の本体\n2 行目");
            assertThat(description.getParagraphs().get(0).getCTP().xmlText()).contains("w:hyperlink");
            assertThat(table.getRow(1).getCell(0).getParagraphs().get(0).getRuns().get(0).isBold()).isTrue();
            assertThat(table.getRow(2).getCell(0).getParagraphs().get(0).getRuns().get(0).getStyle())
                    .isEqualTo("VerbatimChar");
            // 本文の幅いっぱい
            int total = table.getCTTbl().getTblGrid().getGridColList().stream()
                    .mapToInt(g -> ((BigInteger) g.getW()).intValue()).sum();
            assertThat(total).isBetween(9600, 9700);
        }
    }

    @Test
    void colspanAndRowspanBecomeMergedCells() throws Exception {
        String html = """
                <table>
                  <tr><th colspan="3">見出し</th></tr>
                  <tr><td rowspan="2">A</td><td>B</td><td>C</td></tr>
                  <tr><td colspan="2">D</td></tr>
                  <tr><td>E</td></tr>
                </table>
                """;

        try (XWPFDocument doc = convert(html)) {
            XWPFTable table = doc.getTables().get(0);
            assertThat(table.getCTTbl().getTblGrid().sizeOfGridColArray()).isEqualTo(3);
            // 1 行目: 3 列を結合した 1 セル
            assertThat(table.getRow(0).getTableCells()).hasSize(1);
            assertThat(tcPr(table.getRow(0).getCell(0)).getGridSpan().getVal()).isEqualTo(BigInteger.valueOf(3));
            // 2 行目: A は縦に結合の開始
            assertThat(cellText(table, 1)).containsExactly("A", "B", "C");
            assertThat(tcPr(table.getRow(1).getCell(0)).getVMerge().getVal()).isEqualTo(STMerge.RESTART);
            // 3 行目: A の続き + D（2 列）
            XWPFTableRow third = table.getRow(2);
            assertThat(third.getTableCells()).hasSize(2);
            assertThat(tcPr(third.getCell(0)).getVMerge().getVal()).isEqualTo(STMerge.CONTINUE);
            assertThat(third.getCell(0).getText()).isEmpty();
            assertThat(third.getCell(1).getText()).isEqualTo("D");
            assertThat(tcPr(third.getCell(1)).getGridSpan().getVal()).isEqualTo(BigInteger.TWO);
            // 4 行目: 足りないマスは空のセルで埋める
            assertThat(cellText(table, 3)).containsExactly("E", "", "");
            // 行ごとのセルの幅の合計がそろう
            int first = rowWidth(table.getRow(0));
            for (XWPFTableRow row : table.getRows()) {
                assertThat(rowWidth(row)).isEqualTo(first);
            }
        }
    }

    @Test
    void rowspanZeroExtendsToEndOfRowGroup() throws Exception {
        String html = """
                <table>
                  <tbody>
                    <tr><td rowspan="0">A</td><td>1</td></tr>
                    <tr><td>2</td></tr>
                    <tr><td>3</td></tr>
                  </tbody>
                  <tbody>
                    <tr><td>B</td><td>4</td></tr>
                  </tbody>
                </table>
                """;

        try (XWPFDocument doc = convert(html)) {
            XWPFTable table = doc.getTables().get(0);
            assertThat(tcPr(table.getRow(2).getCell(0)).getVMerge().getVal()).isEqualTo(STMerge.CONTINUE);
            assertThat(cellText(table, 2)).containsExactly("", "3");
            assertThat(cellText(table, 3)).containsExactly("B", "4");
            assertThat(tcPr(table.getRow(3).getCell(0)).isSetVMerge()).isFalse();
        }
    }

    @Test
    void blocksAndNestedTablesInCells(@TempDir Path dir) throws Exception {
        ImageIO.write(new BufferedImage(2000, 100, BufferedImage.TYPE_INT_RGB), "png", dir.resolve("wide.png").toFile());
        String html = """
                <table>
                  <tr>
                    <td width="50%"><p>段落 1</p><p>段落 2</p><ul><li>項目</li></ul><pre>code</pre></td>
                    <td width="50%"><img src="wide.png" alt="横長">
                      <table><tr><td>入れ子</td></tr></table>
                    </td>
                  </tr>
                </table>
                """;
        Path input = dir.resolve("in.md");
        Files.writeString(input, html);
        Path output = dir.resolve("out.docx");
        Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);

        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            XWPFTable table = doc.getTables().get(0);
            XWPFTableCell left = table.getRow(0).getCell(0);
            assertThat(left.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("TableText", "TableText", "ListParagraph", "SourceCode");
            assertThat(left.getParagraphs().get(2).getNumID()).isNotNull();

            XWPFTableCell right = table.getRow(0).getCell(1);
            var picture = right.getParagraphs().get(0).getRuns().stream()
                    .flatMap(r -> r.getEmbeddedPictures().stream()).findFirst().orElseThrow();
            // 画像はセルの幅（約 241pt から余白を除く）に縮小される
            assertThat(picture.getWidth()).isLessThan(235.0);
            assertThat(right.getTables()).singleElement()
                    .extracting(t -> t.getRow(0).getCell(0).getText()).isEqualTo("入れ子");
            // セルは段落で終わる（Word の規則）
            List<IBodyElement> elements = right.getBodyElements();
            assertThat(elements.get(elements.size() - 1)).isInstanceOf(XWPFParagraph.class);
        }
    }

    @Test
    void cellStartingWithNestedTableHasNoEmptyFirstParagraph() throws Exception {
        try (XWPFDocument doc = convert("<table><tr><td><table><tr><td>x</td></tr></table></td></tr></table>\n")) {
            XWPFTableCell cell = doc.getTables().get(0).getRow(0).getCell(0);
            assertThat(cell.getBodyElements().get(0)).isInstanceOf(XWPFTable.class);
            assertThat(cell.getBodyElements().get(cell.getBodyElements().size() - 1)).isInstanceOf(XWPFParagraph.class);
        }
    }

    @Test
    void attributesForWidthColorAlignmentBorderAndCaption() throws Exception {
        String html = """
                <table border="0" width="300" align="center" bgcolor="#eee">
                  <caption>表 1: 一覧</caption>
                  <tr style="background-color: rgb(255, 0, 0)"><td width="100" align="right" valign="top">1</td>
                      <td style="background: #0f0; text-align: center">2</td></tr>
                  <tr><td>3</td><td bgcolor="navy">4</td></tr>
                </table>
                """;

        try (XWPFDocument doc = convert(html)) {
            List<IBodyElement> body = doc.getBodyElements();
            XWPFParagraph caption = (XWPFParagraph) body.get(0);
            assertThat(caption.getStyle()).isEqualTo("Caption");
            assertThat(caption.getText()).isEqualTo("表 1: 一覧");
            XWPFTable table = (XWPFTable) body.get(1);

            var tblPr = table.getCTTbl().getTblPr();
            assertThat(tblPr.getTblBorders().getInsideH().getVal()).isEqualTo(STBorder.NONE);
            assertThat(tblPr.getJc().getVal()).isEqualTo(STJcTable.CENTER);
            assertThat(((BigInteger) tblPr.getTblW().getW()).intValue()).isEqualTo(4500);
            assertThat(table.getCTTbl().getTblGrid().getGridColArray(0).getW()).isEqualTo(BigInteger.valueOf(1500));

            XWPFTableCell one = table.getRow(0).getCell(0);
            assertThat(one.getColor()).isEqualTo("FF0000");
            assertThat(one.getVerticalAlignment()).isEqualTo(XWPFTableCell.XWPFVertAlign.TOP);
            assertThat(one.getParagraphs().get(0).getAlignment()).isEqualTo(ParagraphAlignment.RIGHT);
            XWPFTableCell two = table.getRow(0).getCell(1);
            assertThat(two.getColor()).isEqualTo("00FF00");
            assertThat(two.getParagraphs().get(0).getAlignment()).isEqualTo(ParagraphAlignment.CENTER);
            assertThat(table.getRow(1).getCell(0).getColor()).isEqualTo("EEEEEE");
            assertThat(table.getRow(1).getCell(1).getColor()).isEqualTo("000080");
            // th がないので見出し行の書式にしない
            assertThat(isOn(tblPr.getTblLook().getFirstRow())).isFalse();
        }
    }

    @Test
    void tablesInFootnotesAreWarned() throws Exception {
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert("本文[^1]\n\n[^1]: 注\n\n    <table>\n    <tr><td>x</td></tr>\n    </table>\n",
                        new ByteArrayOutputStream());
        assertThat(result.warnings()).containsExactly("Tables in footnotes are not supported");
    }

    // ---- 表の中の Markdown（空行で分かれた HTML ブロック） ----

    @Test
    void markdownInsideCellsSplitByBlankLines() throws Exception {
        String markdown = """
                <table>
                <tr>
                <th>機能</th>
                <th>説明</th>
                </tr>
                <tr>
                <td>

                **太字** と `code`

                - 項目 1
                - 項目 2

                </td>
                <td>

                ```java
                System.out.println();
                ```

                </td>
                </tr>
                </table>

                後の段落
                """;

        try (XWPFDocument doc = convert(markdown)) {
            List<IBodyElement> body = doc.getBodyElements();
            assertThat(body).hasSize(2);
            XWPFTable table = (XWPFTable) body.get(0);
            assertThat(table.getNumberOfRows()).isEqualTo(2);
            assertThat(cellText(table, 0)).containsExactly("機能", "説明");

            XWPFTableCell left = table.getRow(1).getCell(0);
            assertThat(left.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("TableText", "ListParagraph", "ListParagraph");
            assertThat(left.getParagraphs().get(0).getText()).isEqualTo("太字 と code");
            assertThat(left.getParagraphs().get(0).getRuns().get(0).isBold()).isTrue();
            assertThat(left.getParagraphs().get(1).getNumID()).isNotNull();

            XWPFTableCell right = table.getRow(1).getCell(1);
            assertThat(right.getParagraphs()).extracting(XWPFParagraph::getStyle).containsExactly("SourceCode");
            assertThat(right.getText()).isEqualTo("System.out.println();");

            XWPFParagraph after = (XWPFParagraph) body.get(1);
            assertThat(after.getText()).isEqualTo("後の段落");
            assertThat(after.getStyle()).isEqualTo("Normal");
        }
    }

    @Test
    void markdownTableInsideHtmlCellBecomesNestedTable() throws Exception {
        String markdown = """
                <table><tr><td>

                | キー | 値 |
                |---|---|
                | page.size | A4 |

                表の後の文

                </td></tr></table>
                """;

        try (XWPFDocument doc = convert(markdown)) {
            assertThat(doc.getTables()).hasSize(1);
            XWPFTableCell cell = doc.getTables().get(0).getRow(0).getCell(0);
            List<IBodyElement> elements = cell.getBodyElements();
            // 先頭の空の段落は除かれ、表の後の文は表の後に出る
            assertThat(elements.get(0)).isInstanceOf(XWPFTable.class);
            XWPFTable nested = (XWPFTable) elements.get(0);
            assertThat(cellText(nested, 1)).containsExactly("page.size", "A4");
            assertThat(nested.getStyleID()).isEqualTo("TableGrid");
            assertThat(elements.get(elements.size() - 1)).isInstanceOf(XWPFParagraph.class);
            assertThat(((XWPFParagraph) elements.get(elements.size() - 1)).getText()).isEqualTo("表の後の文");
        }
    }

    @Test
    void diagramInsideHtmlCellIsScaledToCell() throws Exception {
        String markdown = """
                <table><tr><td width="50%">

                ```mermaid
                graph TD; A-->B;
                ```

                </td><td>説明</td></tr></table>
                """;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().diagramRenderer(new WideDiagramRenderer())
                .diagramCache(Md2Docx.DiagramCache.NONE).build().convert(markdown, out);

        assertThat(result.warnings()).isEmpty();
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            XWPFTableCell cell = doc.getTables().get(0).getRow(0).getCell(0);
            XWPFParagraph figure = cell.getParagraphs().get(0);
            assertThat(figure.getStyle()).isEqualTo("Figure");
            var picture = figure.getRuns().stream().flatMap(r -> r.getEmbeddedPictures().stream()).findFirst()
                    .orElseThrow();
            // 本文の半分（約 241pt）から余白を除いた幅に収まる
            assertThat(picture.getWidth()).isLessThan(235.0);
        }
    }

    @Test
    void unclosedTableConsumesTheRestWithWarning() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert("<table><tr><td>\n\n段落\n\n# 見出し\n", out);

        assertThat(result.warnings()).singleElement().asString().contains("not closed");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            XWPFTableCell cell = doc.getTables().get(0).getRow(0).getCell(0);
            assertThat(cell.getParagraphs()).extracting(XWPFParagraph::getText).containsExactly("段落", "見出し");
            assertThat(doc.getParagraphs()).isEmpty();
        }
    }

    /** 横長の図（セルの幅に縮小されることの確認用）。 */
    private static final class WideDiagramRenderer implements io.github.naofum.md2doc4j.spi.DiagramRenderer {

        @Override
        public String name() {
            return "wide";
        }

        @Override
        public boolean supports(String language) {
            return "mermaid".equals(language);
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public io.github.naofum.md2doc4j.spi.RenderedDiagram render(io.github.naofum.md2doc4j.spi.DiagramRequest request) {
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(new BufferedImage(1200, 100, BufferedImage.TYPE_INT_RGB), "png", png);
                return new io.github.naofum.md2doc4j.spi.RenderedDiagram(png.toByteArray(), null, 1200, 100);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    }

    // ---- 補助 ----

    private static XWPFDocument convert(String markdown) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert(markdown, out);
        assertThat(result.warnings()).isEmpty();
        return new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
    }

    private static boolean isOn(Object value) {
        String v = String.valueOf(value).toLowerCase(java.util.Locale.ROOT);
        return v.equals("1") || v.equals("true") || v.equals("on");
    }

    private static List<String> cellText(XWPFTable table, int row) {
        return table.getRow(row).getTableCells().stream().map(XWPFTableCell::getText).toList();
    }

    private static CTTcPr tcPr(XWPFTableCell cell) {
        return cell.getCTTc().getTcPr();
    }

    private static int rowWidth(XWPFTableRow row) {
        return row.getTableCells().stream()
                .mapToInt(c -> ((BigInteger) c.getCTTc().getTcPr().getTcW().getW()).intValue()).sum();
    }
}
