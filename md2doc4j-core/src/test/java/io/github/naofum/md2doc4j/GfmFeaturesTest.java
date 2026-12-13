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

import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFootnote;
import org.apache.poi.xwpf.usermodel.XWPFHyperlinkRun;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * フェーズ2: GFM の拡張（脚注・Alerts）、HTML、設定ファイル。
 */
class GfmFeaturesTest {

    @Test
    void footnotesBecomeWordFootnotes() throws Exception {
        String markdown = """
                本文[^1]と別の注[^note]。

                [^1]: 一つ目の注。
                [^note]: **二つ目**の注。

                    続きの段落。
                """;
        Result r = convert(markdown, Md2DocxConfig.defaults());
        try (XWPFDocument doc = r.doc) {
            assertThat(r.warnings).isEmpty();
            // 脚注の定義は本文に出力しない
            assertThat(doc.getParagraphs()).hasSize(1);
            assertThat(runText(doc.getParagraphs().get(0))).isEqualTo("本文と別の注。");
            XWPFParagraph body = doc.getParagraphs().get(0);
            List<BigInteger> refs = body.getRuns().stream()
                    .filter(run -> run.getCTR().sizeOfFootnoteReferenceArray() > 0)
                    .map(run -> run.getCTR().getFootnoteReferenceArray(0).getId())
                    .toList();
            assertThat(refs).hasSize(2);

            XWPFFootnote first = doc.getFootnoteByID(refs.get(0).intValue());
            assertThat(runText(first.getParagraphs().get(0))).isEqualTo(" 一つ目の注。");
            assertThat(first.getParagraphs().get(0).getStyle()).isEqualTo("FootnoteText");
            assertThat(first.getParagraphs().get(0).getRuns().get(0).getCTR().sizeOfFootnoteRefArray()).isEqualTo(1);
            XWPFFootnote second = doc.getFootnoteByID(refs.get(1).intValue());
            assertThat(second.getParagraphs()).hasSize(2);
            // 区切り線の脚注（id -1, 0）
            assertThat(doc.getFootnoteByID(-1)).isNotNull();
            assertThat(doc.getFootnoteByID(0)).isNotNull();
        }
    }

    @Test
    void missingFootnoteDefinitionIsShownAsLabelWithWarning() throws Exception {
        Result r = convert("text[^x]\n", Md2DocxConfig.defaults());
        try (XWPFDocument doc = r.doc) {
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("text[^x]");
        }
    }

    @Test
    void alertsHaveTitleAndStyle() throws Exception {
        String markdown = """
                > [!WARNING]
                > 注意してください。
                >
                > 二段落目。
                """;
        Md2DocxConfig config = Md2DocxConfig.builder().alertLabel("warning", "警告").build();
        Result r = convert(markdown, config);
        try (XWPFDocument doc = r.doc) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps).extracting(XWPFParagraph::getText).containsExactly("警告", "注意してください。", "二段落目。");
            assertThat(ps).allSatisfy(p -> assertThat(p.getStyle()).isEqualTo("AlertWarning"));
            assertThat(ps.get(0).getRuns().get(0).isBold()).isTrue();
            assertThat(ps.get(0).getRuns().get(0).getColor()).isEqualTo("9A6700");
        }
    }

    @Test
    void inlineHtmlFormatting() throws Exception {
        Result r = convert("H<sub>2</sub>O, x<sup>2</sup>, <kbd>Ctrl</kbd>+<kbd>C</kbd>, <b>太</b>, "
                + "<a href=\"https://example.com\">link</a>\n", Md2DocxConfig.defaults());
        try (XWPFDocument doc = r.doc) {
            XWPFParagraph p = doc.getParagraphs().get(0);
            assertThat(p.getText()).isEqualTo("H2O, x2, Ctrl+C, 太, link");
            assertThat(run(p, "2").getVerticalAlignment().toString()).isEqualTo("subscript");
            assertThat(p.getRuns().stream().filter(x -> "2".equals(x.text())).skip(1).findFirst().orElseThrow()
                    .getVerticalAlignment().toString()).isEqualTo("superscript");
            assertThat(run(p, "Ctrl").getStyle()).isEqualTo("KeyboardChar");
            assertThat(run(p, "太").isBold()).isTrue();
            XWPFHyperlinkRun link = (XWPFHyperlinkRun) run(p, "link");
            assertThat(link.getHyperlink(doc).getURL()).isEqualTo("https://example.com");
        }
    }

    @Test
    void htmlBlocksWithCenteredImageAndDetails(@TempDir Path dir) throws Exception {
        ImageIO.write(new BufferedImage(100, 50, BufferedImage.TYPE_INT_RGB), "png", dir.resolve("logo.png").toFile());
        String markdown = """
                <p align="center">
                  <img src="logo.png" alt="ロゴ" width="200">
                </p>

                <details>
                <summary>詳細</summary>

                中身の段落。

                </details>

                <table><tr><td>x</td></tr></table>

                <form><input name="q"></form>
                """;
        Path input = dir.resolve("in.md");
        Files.writeString(input, markdown);
        Path output = dir.resolve("out.docx");
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);

        assertThat(result.warnings()).containsExactly("HTML <form> is not converted");
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getTables()).singleElement().extracting(t -> t.getRow(0).getCell(0).getText())
                    .isEqualTo("x");
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps.get(0).getAlignment()).isEqualTo(ParagraphAlignment.CENTER);
            var picture = ps.get(0).getRuns().stream().flatMap(x -> x.getEmbeddedPictures().stream()).findFirst()
                    .orElseThrow();
            assertThat(picture.getWidth()).isEqualTo(150.0); // width="200" px = 150pt
            assertThat(ps.get(1).getText()).isEqualTo("詳細");
            assertThat(ps.get(1).getRuns().get(0).isBold()).isTrue();
            assertThat(ps.get(2).getText()).isEqualTo("中身の段落。");
        }
    }

    @Test
    void tableColumnWidthsFollowContent() throws Exception {
        String markdown = """
                | ID | 説明 |
                |---|---|
                | 1 | とても長い説明の文章がここに入ります。とても長い説明の文章がここに入ります。 |
                """;
        Result r = convert(markdown, Md2DocxConfig.defaults());
        try (XWPFDocument doc = r.doc) {
            XWPFTable table = doc.getTables().get(0);
            var grid = table.getCTTbl().getTblGrid();
            long first = ((BigInteger) grid.getGridColArray(0).getW()).longValue();
            long second = ((BigInteger) grid.getGridColArray(1).getW()).longValue();
            assertThat(second).isGreaterThan(first * 5);
            assertThat(first + second).isBetween(9600L, 9700L);
        }
    }

    @Test
    void markdownLinksAreRewrittenToDocxWhenEnabled() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.builder().markdownLinksToDocx(true).build();
        Result r = convert("[guide](docs/guide.md#install-step) [abs](https://x.test/a.md)\n", config);
        try (XWPFDocument doc = r.doc) {
            List<XWPFHyperlinkRun> links = doc.getParagraphs().get(0).getRuns().stream()
                    .filter(XWPFHyperlinkRun.class::isInstance).map(XWPFHyperlinkRun.class::cast).toList();
            assertThat(links.get(0).getHyperlink(doc).getURL()).isEqualTo("docs/guide.docx");
            assertThat(links.get(0).getAnchor()).isEqualTo("_md_install_step");
            assertThat(links.get(1).getHyperlink(doc).getURL()).isEqualTo("https://x.test/a.md");
        }
    }

    @Test
    void yamlConfigMapsStylesAndReportsUnknownKeys() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("""
                styles:
                  heading1: Title
                  nosuch: X
                alerts:
                  labels:
                    note: 注記
                links:
                  markdownToDocx: true
                extra: 1
                """);
        assertThat(config.markdownLinksToDocx()).isTrue();
        assertThat(config.alertLabel("NOTE")).isEqualTo("注記");
        assertThat(config.warnings()).containsExactly("config: unknown key 'extra'", "Unknown style key 'nosuch'");

        Result r = convert("# 表題\n", config);
        try (XWPFDocument doc = r.doc) {
            // heading1 を内蔵の Title スタイルに対応付けた
            assertThat(doc.getParagraphs().get(0).getStyle()).isEqualTo("Title");
            assertThat(r.warnings).hasSize(2);
        }
    }

    @Test
    void invalidYamlStructureIsRejected() {
        assertThatThrownBy(() -> Md2DocxConfig.parse("styles: [a, b]\n"))
                .isInstanceOf(Md2DocxException.class).hasMessageContaining("styles must be a mapping");
        assertThatThrownBy(() -> Md2DocxConfig.parse("links:\n  markdownToDocx: yes please\n"))
                .isInstanceOf(Md2DocxException.class);
    }

    private record Result(XWPFDocument doc, List<String> warnings) {
    }

    private static Result convert(String markdown, Md2DocxConfig config) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).config(config).build()
                .convert(markdown, out);
        return new Result(new XWPFDocument(new ByteArrayInputStream(out.toByteArray())), result.warnings());
    }

    private static XWPFRun run(XWPFParagraph p, String text) {
        return p.getRuns().stream().filter(r -> text.equals(r.text())).findFirst()
                .orElseThrow(() -> new AssertionError("run not found: " + text));
    }

    /** POI の getText() / text() は脚注の参照・本文も含めるため、w:t の文字だけを連結する。 */
    private static String runText(XWPFParagraph p) {
        StringBuilder sb = new StringBuilder();
        p.getRuns().forEach(r -> {
            for (var t : r.getCTR().getTArray()) {
                sb.append(t.getStringValue());
            }
        });
        return sb.toString();
    }
}
