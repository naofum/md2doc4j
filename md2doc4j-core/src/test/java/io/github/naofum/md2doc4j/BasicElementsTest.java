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
import org.apache.poi.xwpf.usermodel.XWPFHyperlinkRun;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STStyleType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * フェーズ1: Markdown の基本要素の変換。
 */
class BasicElementsTest {

    @Test
    void bulletAndOrderedListsUseNumberingWithLevels() throws Exception {
        String markdown = """
                - a
                  - b
                - c

                3. x
                4. y

                between

                1. restart
                """;
        try (XWPFDocument doc = convert(markdown)) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps).extracting(XWPFParagraph::getText)
                    .containsExactly("a", "b", "c", "x", "y", "between", "restart");
            assertThat(ps.get(5).getStyle()).isEqualTo("Normal");
            ps = List.of(ps.get(0), ps.get(1), ps.get(2), ps.get(3), ps.get(4), ps.get(6));
            assertThat(ps).allSatisfy(p -> assertThat(p.getStyle()).isEqualTo("ListParagraph"));
            assertThat(ps.get(0).getNumIlvl()).isEqualTo(BigInteger.ZERO);
            assertThat(ps.get(1).getNumIlvl()).isEqualTo(BigInteger.ONE);
            assertThat(ps.get(0).getNumID()).isEqualTo(ps.get(2).getNumID());
            assertThat(ps.get(0).getNumFmt()).isEqualTo("bullet");

            BigInteger ordered = ps.get(3).getNumID();
            assertThat(ps.get(4).getNumID()).isEqualTo(ordered);
            assertThat(ps.get(3).getNumFmt()).isEqualTo("decimal");
            assertThat(startOverride(doc, ordered)).isEqualTo(3);
            assertThat(ps.get(5).getNumID()).isNotEqualTo(ordered);
            assertThat(startOverride(doc, ps.get(5).getNumID())).isEqualTo(1);
        }
    }

    @Test
    void continuationParagraphsInListItemAreIndentedWithoutNumber() throws Exception {
        String markdown = """
                1. first

                   continued

                   ```
                   code
                   ```
                """;
        try (XWPFDocument doc = convert(markdown)) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps.get(0).getNumID()).isNotNull();
            assertThat(ps.get(1).getNumID()).isNull();
            assertThat(ps.get(1).getIndentationLeft()).isEqualTo(420);
            assertThat(ps.get(2).getStyle()).isEqualTo("SourceCode");
            assertThat(ps.get(2).getIndentationLeft()).isEqualTo(420);
        }
    }

    @Test
    void taskListItemsHaveCheckboxesInsteadOfBullets() throws Exception {
        try (XWPFDocument doc = convert("- [ ] todo\n- [x] done\n")) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps).extracting(XWPFParagraph::getText).containsExactly("\u2610 todo", "\u2611 done");
            assertThat(ps.get(0).getNumID()).isNull();
        }
    }

    @Test
    void blockQuoteUsesQuoteStyleAndNestedQuotesAreIndented() throws Exception {
        try (XWPFDocument doc = convert("> quote\n>\n> > nested\n")) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps.get(0).getStyle()).isEqualTo("Quote");
            assertThat(ps.get(0).getIndentationLeft()).isEqualTo(-1);
            assertThat(ps.get(1).getStyle()).isEqualTo("Quote");
            assertThat(ps.get(1).getIndentationLeft()).isEqualTo(840);
        }
    }

    @Test
    void codeBlockKeepsLinesAndTabs() throws Exception {
        try (XWPFDocument doc = convert("```java\nif (a) {\n\treturn;\n}\n```\n")) {
            XWPFParagraph p = doc.getParagraphs().get(0);
            assertThat(p.getStyle()).isEqualTo("SourceCode");
            assertThat(p.getText()).isEqualTo("if (a) {\n    return;\n}");
        }
    }

    @Test
    void thematicBreakIsHorizontalRuleParagraph() throws Exception {
        try (XWPFDocument doc = convert("a\n\n---\n\nb\n")) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("Normal", "HorizontalRule", "Normal");
        }
    }

    @Test
    void externalLinksAndHeadingAnchors() throws Exception {
        String markdown = """
                # 概要 Overview

                See [docs](https://example.com/docs) and [top](#概要-overview).
                """;
        try (XWPFDocument doc = convert(markdown)) {
            XWPFParagraph p = doc.getParagraphs().get(1);
            List<XWPFHyperlinkRun> links = p.getRuns().stream()
                    .filter(XWPFHyperlinkRun.class::isInstance).map(XWPFHyperlinkRun.class::cast).toList();
            assertThat(links).hasSize(2);
            assertThat(links.get(0).getHyperlink(doc).getURL()).isEqualTo("https://example.com/docs");
            assertThat(links.get(0).getStyle()).isEqualTo("Hyperlink");
            assertThat(links.get(1).getAnchor()).isEqualTo("_md_概要_overview");
            assertThat(doc.getParagraphs().get(0).getCTP().getBookmarkStartArray(0).getName())
                    .isEqualTo("_md_概要_overview");
            assertThat(p.getText()).isEqualTo("See docs and top.");
        }
    }

    @Test
    void localImageIsEmbeddedAndScaledToTextWidth(@TempDir Path dir) throws Exception {
        Path png = dir.resolve("wide image.png");
        ImageIO.write(new BufferedImage(2000, 500, BufferedImage.TYPE_INT_RGB), "png", png.toFile());
        Path input = dir.resolve("doc.md");
        Files.writeString(input, "![広い画像](wide%20image.png)\n");
        Path output = dir.resolve("doc.docx");

        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);

        assertThat(result.warnings()).isEmpty();
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            XWPFParagraph p = doc.getParagraphs().get(0);
            assertThat(p.getStyle()).isEqualTo("Figure");
            var picture = p.getRuns().get(0).getEmbeddedPictures().get(0);
            // A4・左右 20mm の本文幅 = 9638 twip = 481.9pt
            double widthPt = picture.getWidth();
            assertThat(widthPt).isBetween(480.0, 482.5);
            assertThat(picture.getDepth()).isBetween(widthPt / 4 - 1, widthPt / 4 + 1);
            assertThat(p.getRuns().get(0).getCTR().getDrawingArray(0).getInlineArray(0).getDocPr().getDescr())
                    .isEqualTo("広い画像");
        }
    }

    @Test
    void missingAndRemoteImagesFallBackToAltTextWithWarnings() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert("![none](missing.png) ![logo](https://example.com/logo.png)\n", out);

        assertThat(result.warnings()).hasSize(2);
        assertThat(result.warnings().get(0)).contains("image not found");
        assertThat(result.warnings().get(1)).contains("remote images are not downloaded");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("none logo");
        }
    }

    @Test
    void softLineBreakBetweenJapaneseCharactersHasNoSpace() throws Exception {
        try (XWPFDocument doc = convert("日本語の\n文章と English\ntext\n")) {
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("日本語の文章と English text");
        }
    }

    @Test
    void htmlLineBreakIsConverted() throws Exception {
        try (XWPFDocument doc = convert("a<br>b\n")) {
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("a\nb");
        }
    }

    @Test
    void tableWithHeaderAndAlignment() throws Exception {
        String markdown = """
                | 名前 | 数 |
                |:-----|---:|
                | りんご | 3 |
                | **梨** |  |
                """;
        try (XWPFDocument doc = convert(markdown)) {
            XWPFTable table = doc.getTables().get(0);
            assertThat(table.getStyleID()).isEqualTo("TableGrid");
            assertThat(table.getNumberOfRows()).isEqualTo(3);
            assertThat(table.getRow(0).isRepeatHeader()).isTrue();
            assertThat(table.getRow(0).getCell(0).getText()).isEqualTo("名前");
            assertThat(table.getRow(0).getCell(0).getParagraphs().get(0).getRuns().get(0).isBold()).isTrue();
            assertThat(table.getRow(1).getCell(1).getParagraphs().get(0).getAlignment()).isEqualTo(ParagraphAlignment.RIGHT);
            assertThat(table.getRow(2).getCell(0).getText()).isEqualTo("梨");
        }
    }

    @Test
    void builtInTemplateIsA4WithBuiltInStyles() throws Exception {
        try (XWPFDocument doc = convert("# t\n")) {
            var sectPr = doc.getDocument().getBody().getSectPr();
            assertThat(sectPr.getPgSz().getW()).isEqualTo(BigInteger.valueOf(11906));
            assertThat(doc.getStyles().getStyle("Heading1").getName()).isEqualTo("heading 1");
            assertThat(doc.getStyles().getStyle("SourceCode")).isNotNull();
        }
    }

    @Test
    void templateStylesAreResolvedByBuiltInNameAndMissingStylesAreAdded(@TempDir Path dir) throws Exception {
        // 日本語版 Word の文書のように、styleId が "1"、組み込み名が "heading 1" のスタイルだけを持つテンプレート
        Path template = dir.resolve("ja.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            var styles = doc.createStyles();
            CTStyle normal = CTStyle.Factory.newInstance();
            normal.setStyleId("a");
            normal.setType(STStyleType.PARAGRAPH);
            normal.setDefault(true);
            normal.addNewName().setVal("Normal");
            styles.addStyle(new org.apache.poi.xwpf.usermodel.XWPFStyle(normal, styles));
            CTStyle heading = CTStyle.Factory.newInstance();
            heading.setStyleId("1");
            heading.setType(STStyleType.PARAGRAPH);
            heading.addNewName().setVal("heading 1");
            heading.addNewBasedOn().setVal("a");
            styles.addStyle(new org.apache.poi.xwpf.usermodel.XWPFStyle(heading, styles));
            try (OutputStream out = Files.newOutputStream(template)) {
                doc.write(out);
            }
        }
        Path input = dir.resolve("in.md");
        Files.writeString(input, "# 見出し\n\n本文\n\n```\ncode\n```\n");
        Path output = dir.resolve("out.docx");

        Md2Docx.builder().template(template).diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);

        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle).containsExactly("1", "a", "SourceCode");
            // 追加されたスタイルの basedOn はテンプレートの標準スタイル（"a"）を指す
            assertThat(doc.getStyles().getStyle("SourceCode").getBasisStyleID()).isEqualTo("a");
        }
    }

    private static XWPFDocument convert(String markdown) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(markdown, out);
        return new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
    }

    private static int startOverride(XWPFDocument doc, BigInteger numId) {
        var num = doc.getNumbering().getNum(numId).getCTNum();
        return num.getLvlOverrideArray(0).getStartOverride().getVal().intValue();
    }
}
