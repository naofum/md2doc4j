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

import org.apache.poi.ooxml.POIXMLProperties;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTFonts;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LayoutTest {

    // ---- 用紙・余白 ----

    @Test
    void pageSizeOrientationAndMarginsFromYaml() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("""
                page:
                  size: A3
                  orientation: landscape
                  margin: { top: 15mm, left: 2cm, right: 1in, bottom: 36pt }
                """);

        try (XWPFDocument doc = convert(config, "# 見出し\n")) {
            CTSectPr sectPr = doc.getDocument().getBody().getSectPr();
            assertThat(sectPr.getPgSz().getW()).isEqualTo(BigInteger.valueOf(23811));
            assertThat(sectPr.getPgSz().getH()).isEqualTo(BigInteger.valueOf(16838));
            assertThat(sectPr.getPgSz().getOrient()).isEqualTo(STPageOrientation.LANDSCAPE);
            assertThat(sectPr.getPgMar().getTop()).isEqualTo(BigInteger.valueOf(850));
            assertThat(sectPr.getPgMar().getLeft()).isEqualTo(BigInteger.valueOf(1134));
            assertThat(sectPr.getPgMar().getRight()).isEqualTo(BigInteger.valueOf(1440));
            assertThat(sectPr.getPgMar().getBottom()).isEqualTo(BigInteger.valueOf(720));
        }
    }

    @Test
    void customPaperSizeAndSingleMarginValue() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("page: { size: 100mm x 150mm, margin: 10 }\n");

        try (XWPFDocument doc = convert(config, "本文\n")) {
            CTSectPr sectPr = doc.getDocument().getBody().getSectPr();
            assertThat(sectPr.getPgSz().getW()).isEqualTo(BigInteger.valueOf(5669));
            assertThat(sectPr.getPgSz().getH()).isEqualTo(BigInteger.valueOf(8504));
            assertThat(sectPr.getPgMar().getTop()).isEqualTo(BigInteger.valueOf(567));
            assertThat(sectPr.getPgMar().getRight()).isEqualTo(BigInteger.valueOf(567));
        }
    }

    @Test
    void pageSettingsOverrideOnlySpecifiedTemplateValues(@TempDir Path dir) throws Exception {
        Path template = dir.resolve("t.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            CTSectPr sectPr = doc.getDocument().getBody().addNewSectPr();
            sectPr.addNewPgSz().setW(BigInteger.valueOf(12240));
            sectPr.getPgSz().setH(BigInteger.valueOf(15840));
            sectPr.addNewPgMar().setTop(BigInteger.valueOf(1000));
            sectPr.getPgMar().setLeft(BigInteger.valueOf(1000));
            try (OutputStream out = Files.newOutputStream(template)) {
                doc.write(out);
            }
        }
        Md2DocxConfig config = Md2DocxConfig.builder().orientation("landscape").margin("left", "30mm").build();

        try (XWPFDocument doc = convert(Md2Docx.builder().template(template).config(config), "本文\n")) {
            CTSectPr sectPr = doc.getDocument().getBody().getSectPr();
            assertThat(sectPr.getPgSz().getW()).isEqualTo(BigInteger.valueOf(15840));
            assertThat(sectPr.getPgSz().getH()).isEqualTo(BigInteger.valueOf(12240));
            assertThat(sectPr.getPgMar().getTop()).isEqualTo(BigInteger.valueOf(1000));
            assertThat(sectPr.getPgMar().getLeft()).isEqualTo(BigInteger.valueOf(1701));
        }
    }

    @Test
    void invalidLayoutValuesAreRejectedWithLocation() {
        assertThatThrownBy(() -> Md2DocxConfig.parse("page: { margin: { top: wide } }\n"))
                .isInstanceOf(Md2DocxException.class).hasMessageContaining("page").hasMessageContaining("wide");
        assertThatThrownBy(() -> Md2DocxConfig.parse("page: { size: A9 }\n"))
                .hasMessageContaining("invalid paper size 'A9'");
        assertThatThrownBy(() -> Md2DocxConfig.parse("fonts: { body: { size: big } }\n"))
                .hasMessageContaining("fonts.body");
        assertThatThrownBy(() -> Md2DocxConfig.parse("fonts: { heading: { color: blue } }\n"))
                .hasMessageContaining("invalid color 'blue'");
        assertThatThrownBy(() -> Md2DocxConfig.parse("toc: { depth: 9 }\n")).hasMessageContaining("toc.depth");
    }

    // ---- 文字 ----

    @Test
    void fontsAreAppliedToDefaultsAndStyles() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("""
                fonts:
                  body: { latin: Arial, eastAsia: メイリオ, size: 10.5pt }
                  heading: { family: Yu Gothic, color: "#C00000" }
                  heading1: { size: 18, bold: false }
                  code: Consolas
                """);

        try (XWPFDocument doc = convert(config, "# 見出し\n\n本文\n\n```\ncode\n```\n")) {
            CTRPr defaults = doc.getStyles().getCtStyles().getDocDefaults().getRPrDefault().getRPr();
            assertThat(defaults.getRFontsArray(0).getAscii()).isEqualTo("Arial");
            assertThat(defaults.getRFontsArray(0).getEastAsia()).isEqualTo("メイリオ");
            assertThat(defaults.getSzArray(0).getVal()).isEqualTo(BigInteger.valueOf(21));

            CTRPr h1 = style(doc, "Heading1").getRPr();
            assertThat(h1.getRFontsArray(0).getAscii()).isEqualTo("Yu Gothic");
            assertThat(color(h1)).isEqualTo("C00000");
            assertThat(h1.getSzArray(0).getVal()).isEqualTo(BigInteger.valueOf(36));
            assertThat(h1.xmlText()).contains("w:b w:val=\"off\"");
            assertThat(color(style(doc, "Heading3").getRPr())).isEqualTo("C00000");
            assertThat(color(style(doc, "Title").getRPr())).isEqualTo("C00000");
            assertThat(style(doc, "SourceCode").getRPr().getRFontsArray(0).getEastAsia()).isEqualTo("Consolas");

            // 子要素はスキーマの順（rFonts, b, color, sz）
            assertThat(childNames(h1)).containsSubsequence("rFonts", "b", "color", "sz", "szCs");
        }
    }

    @Test
    void fontsReplaceThemeFontsOfTemplateStyles(@TempDir Path dir) throws Exception {
        Path template = dir.resolve("t.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            CTStyle h1 = doc.createStyles().getCtStyles().addNewStyle();
            h1.setStyleId("1");
            h1.setType(org.openxmlformats.schemas.wordprocessingml.x2006.main.STStyleType.PARAGRAPH);
            h1.addNewName().setVal("heading 1");
            CTRPr rPr = h1.addNewRPr();
            CTFonts fonts = rPr.addNewRFonts();
            fonts.setAsciiTheme(org.openxmlformats.schemas.wordprocessingml.x2006.main.STTheme.MAJOR_H_ANSI);
            fonts.setEastAsiaTheme(org.openxmlformats.schemas.wordprocessingml.x2006.main.STTheme.MAJOR_EAST_ASIA);
            rPr.addNewSz().setVal(BigInteger.valueOf(32));
            try (OutputStream out = Files.newOutputStream(template)) {
                doc.write(out);
            }
        }
        Md2DocxConfig config = Md2DocxConfig.builder()
                .font("heading1", new Md2DocxConfig.Font("Arial", "游ゴシック", null, null, null)).build();

        try (XWPFDocument doc = convert(Md2Docx.builder().template(template).config(config), "# 見出し\n")) {
            assertThat(doc.getParagraphs().get(0).getStyle()).isEqualTo("1");
            CTFonts fonts = style(doc, "1").getRPr().getRFontsArray(0);
            assertThat(fonts.getAscii()).isEqualTo("Arial");
            assertThat(fonts.getEastAsia()).isEqualTo("游ゴシック");
            assertThat(fonts.isSetAsciiTheme()).isFalse();
            assertThat(fonts.isSetEastAsiaTheme()).isFalse();
            assertThat(style(doc, "1").getRPr().getSzArray(0).getVal()).isEqualTo(BigInteger.valueOf(32));
        }
    }

    @Test
    void unknownFontTargetIsWarned() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("fonts: { nothing: Arial }\n");
        assertThat(config.warnings()).singleElement().asString().contains("fonts.nothing");
    }

    // ---- 目次 ----

    @Test
    void tocMarkerBecomesTocFieldWithLinksToHeadings() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("toc: { title: 目次, depth: 2 }\n");
        String markdown = """
                [TOC]

                # はじめに

                ## 背景

                ### 詳細

                # まとめ
                """;

        try (XWPFDocument doc = convert(config, markdown)) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps.get(0).getStyle()).isEqualTo("TOCHeading");
            assertThat(ps.get(0).getText()).isEqualTo("目次");
            assertThat(ps.subList(1, 4)).extracting(XWPFParagraph::getStyle).containsExactly("TOC1", "TOC2", "TOC1");
            assertThat(ps.subList(1, 4)).extracting(XWPFParagraph::getText).containsExactly("はじめに", "背景", "まとめ");
            String first = ps.get(1).getCTP().xmlText();
            assertThat(first).contains("TOC \\o \"1-2\" \\h \\z \\u").contains("fldCharType=\"begin\"")
                    .contains("w:anchor=\"_md_はじめに\"");
            assertThat(first.indexOf("separate")).isLessThan(first.indexOf("w:hyperlink"));
            assertThat(ps.get(3).getCTP().xmlText()).contains("fldCharType=\"end\"");
            assertThat(ps.get(3).getCTP().xmlText().indexOf("w:hyperlink"))
                    .isLessThan(ps.get(3).getCTP().xmlText().indexOf("fldCharType=\"end\""));
            assertThat(ps.get(4).getStyle()).isEqualTo("Heading1");
            assertThat(doc.isEnforcedUpdateFields()).isTrue();
        }
    }

    @Test
    void generatedTocBetweenCommentsIsReplaced() throws Exception {
        String markdown = """
                <!-- toc -->

                - [A](#a)
                - [B](#b)

                <!-- tocstop -->

                # A

                # B
                """;

        try (XWPFDocument doc = convert(Md2DocxConfig.builder().toc("", 3).updateFieldsOnOpen(false).build(),
                markdown)) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("TOC1", "TOC1", "Heading1", "Heading1");
            assertThat(doc.isEnforcedUpdateFields()).isFalse();
        }
    }

    @Test
    void tocAtStartWithoutMarkerAndGitLabMarker() throws Exception {
        try (XWPFDocument doc = convert(Md2DocxConfig.builder().tocAtStart(true).build(), "# A\n")) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("TOCHeading", "TOC1", "Heading1");
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("Contents");
        }
        try (XWPFDocument doc = convert(Md2DocxConfig.defaults(), "[[_TOC_]]\n\n# A\n")) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("TOCHeading", "TOC1", "Heading1");
        }
    }

    // ---- 改ページ ----

    @Test
    void pageBreakMarkers() throws Exception {
        String markdown = """
                一

                \\newpage

                二

                <!-- pagebreak -->

                三

                <div style="page-break-after: always"></div>

                四
                """;

        try (XWPFDocument doc = convert(Md2DocxConfig.defaults(), markdown)) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getText).containsExactly("一", "二", "三", "四");
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::isPageBreak)
                    .containsExactly(false, true, true, true);
        }
    }

    @Test
    void pageBreakBeforeHeadingSkipsDocumentStartAndHandlesTables() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("page: { breakBeforeHeading: 1 }\n");
        String markdown = """
                # 一章

                ## 節

                # 二章

                \\pagebreak

                | a |
                |---|
                | b |
                """;

        try (XWPFDocument doc = convert(config, markdown)) {
            List<IBodyElement> body = doc.getBodyElements();
            assertThat(((XWPFParagraph) body.get(0)).isPageBreak()).isFalse();
            assertThat(((XWPFParagraph) body.get(1)).isPageBreak()).isFalse();
            assertThat(((XWPFParagraph) body.get(2)).isPageBreak()).isTrue();
            assertThat(((XWPFParagraph) body.get(3)).isPageBreak()).isTrue();
            assertThat(((XWPFParagraph) body.get(3)).getText()).isEmpty();
            assertThat(body.get(4)).isInstanceOf(XWPFTable.class);
        }
    }

    // ---- Front Matter ----

    @Test
    void frontMatterBecomesDocumentProperties() throws Exception {
        String markdown = """
                ---
                title: 設計書
                author: [山田, 佐藤]
                keywords: [md2doc4j, Word]
                date: 2026-12-12
                description: 概要
                docNumber: DOC-001
                revision: 3
                ---
                # 本文
                """;

        try (XWPFDocument doc = convert(Md2DocxConfig.defaults(), markdown)) {
            POIXMLProperties.CoreProperties core = doc.getProperties().getCoreProperties();
            assertThat(core.getTitle()).isEqualTo("設計書");
            assertThat(core.getCreator()).isEqualTo("山田; 佐藤");
            assertThat(core.getKeywords()).isEqualTo("md2doc4j, Word");
            assertThat(core.getDescription()).isEqualTo("概要");
            assertThat(core.getCreated())
                    .isEqualTo(Date.from(LocalDate.of(2026, 12, 12).atStartOfDay(ZoneOffset.UTC).toInstant()));
            POIXMLProperties.CustomProperties custom = doc.getProperties().getCustomProperties();
            assertThat(custom.getProperty("docNumber").getLpwstr()).isEqualTo("DOC-001");
            assertThat(custom.getProperty("revision").getI4()).isEqualTo(3);
            // Front Matter は本文に出力しない
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getText).containsExactly("本文");
        }
    }

    @Test
    void frontMatterTitleCanBeRendered() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("frontMatter: { title: true, properties: false }\n");

        try (XWPFDocument doc = convert(config, "---\ntitle: 表題\n---\n本文\n")) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle).containsExactly("Title", "Normal");
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("表題");
            assertThat(doc.getProperties().getCoreProperties().getTitle()).isNull();
        }
    }

    @Test
    void textThatIsNotYamlMappingIsMarkdown() throws Exception {
        // 水平線 + 見出し 2（setext）として扱う
        try (XWPFDocument doc = convert(Md2DocxConfig.defaults(), "---\n本文\n---\n")) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("HorizontalRule", "Heading2");
        }
    }

    // ---- 補助 ----

    private static XWPFDocument convert(Md2DocxConfig config, String markdown) throws Exception {
        return convert(Md2Docx.builder().config(config), markdown);
    }

    private static XWPFDocument convert(Md2Docx.Builder builder, String markdown) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        builder.diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(markdown, out);
        return new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
    }

    private static CTStyle style(XWPFDocument doc, String id) {
        return doc.getStyles().getCtStyles().getStyleList().stream()
                .filter(s -> id.equals(s.getStyleId())).findFirst().orElseThrow();
    }

    private static String color(CTRPr rPr) {
        return rPr.getColorArray(0).xgetVal().getStringValue();
    }

    private static List<String> childNames(CTRPr rPr) {
        List<String> names = new java.util.ArrayList<>();
        try (var cursor = rPr.newCursor()) {
            if (cursor.toFirstChild()) {
                do {
                    names.add(cursor.getName().getLocalPart());
                } while (cursor.toNextSibling());
            }
        }
        return names;
    }
}
