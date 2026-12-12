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

import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFooter;
import org.apache.poi.xwpf.usermodel.XWPFHeader;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentFinishingTest {

    private static final String FRONT_MATTER = """
            ---
            title: 設計書
            subtitle: 第 1 版
            author: 山田 太郎
            date: 2026-12-12
            ---
            """;

    // ---- 見出しの番号 ----

    @Test
    void headingNumbersAreLinkedToHeadingStyles() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("headings: { numbering: 2 }\ntoc: { title: 目次 }\n");

        try (XWPFDocument doc = convert(config, "[TOC]\n\n# はじめに\n\n## 背景\n\n## 目的\n\n### 詳細\n\n# まとめ\n")) {
            CTAbstractNum headings = doc.getNumbering().getAbstractNums().stream()
                    .map(a -> a.getCTAbstractNum())
                    .filter(a -> a.getName() != null && a.getName().getVal().equals("md2doc4j Headings"))
                    .findFirst().orElseThrow();
            assertThat(headings.getLvlArray(0).getPStyle().getVal()).isEqualTo("Heading1");
            assertThat(headings.getLvlArray(0).getLvlText().getVal()).isEqualTo("%1.");
            assertThat(headings.getLvlArray(1).getLvlText().getVal()).isEqualTo("%1.%2");
            assertThat(headings.getLvlArray(2).isSetPStyle()).isFalse();

            BigInteger numId = style(doc, "Heading1").getPPr().getNumPr().getNumId().getVal();
            assertThat(numId.signum()).isPositive();
            assertThat(style(doc, "Heading2").getPPr().getNumPr().getIlvl().getVal()).isEqualTo(BigInteger.ONE);
            assertThat(style(doc, "Heading3").getPPr().isSetNumPr()).isFalse();
            // 目次の見出しには番号を付けない
            assertThat(style(doc, "TOCHeading").getPPr().getNumPr().getNumId().getVal()).isEqualTo(BigInteger.ZERO);

            // 目次の項目（更新前）にも Word と同じ番号を付ける（番号のないレベル 3 は番号なし）
            assertThat(doc.getParagraphs().subList(1, 6)).extracting(XWPFParagraph::getText)
                    .containsExactly("1. はじめに", "1.1 背景", "1.2 目的", "詳細", "2. まとめ");
        }
    }

    @Test
    void customHeadingNumberFormats() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("headings: { format: [\"第%1章\", \"%1-%2\"] }\n");

        try (XWPFDocument doc = convert(config, "# A\n")) {
            assertThat(config.headingNumbers()).containsExactly("第%1章", "%1-%2");
            assertThat(style(doc, "Heading2").getPPr().isSetNumPr()).isTrue();
            assertThat(style(doc, "Heading3").getPPr().isSetNumPr()).isFalse();
        }
    }

    // ---- ヘッダー・フッター ----

    @Test
    void headerAndFooterWithFieldsAndFrontMatterValues() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("""
                page:
                  header: { left: "{title}", right: "{docNumber}" }
                  footer: "{page} / {pages}"
                """);

        ConversionResultHolder holder = new ConversionResultHolder();
        try (XWPFDocument doc = convert(config, FRONT_MATTER + "本文\n", holder)) {
            XWPFHeaderFooterPolicy policy = doc.getHeaderFooterPolicy();
            XWPFHeader header = policy.getDefaultHeader();
            XWPFParagraph h = header.getParagraphs().get(0);
            assertThat(h.getStyle()).isEqualTo("Header");
            assertThat(h.getText()).isEqualTo("設計書\t\t");
            assertThat(h.getCTP().getPPr().getTabs().sizeOfTabArray()).isEqualTo(2);

            XWPFFooter footer = policy.getDefaultFooter();
            XWPFParagraph f = footer.getParagraphs().get(0);
            assertThat(f.getAlignment()).isEqualTo(ParagraphAlignment.CENTER);
            String xml = f.getCTP().xmlText();
            assertThat(xml).contains(" PAGE ").contains(" NUMPAGES ").contains(" / ");
            assertThat(xml.indexOf(" PAGE ")).isLessThan(xml.indexOf(" / "));
            assertThat(doc.getDocument().getBody().getSectPr().isSetTitlePg()).isFalse();
        }
        assertThat(holder.warnings).singleElement().asString().contains("{docNumber}");
    }

    @Test
    void templateHeaderIsReplacedAndFirstPageCanBeBlank(@TempDir Path dir) throws Exception {
        Path template = dir.resolve("t.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createHeader(HeaderFooterType.DEFAULT).createParagraph().createRun().setText("古いヘッダー");
            try (OutputStream out = Files.newOutputStream(template)) {
                doc.write(out);
            }
        }
        Md2DocxConfig config = Md2DocxConfig.builder().header(null, "新しいヘッダー", null).differentFirstPage(true)
                .build();

        try (XWPFDocument doc = convert(Md2Docx.builder().template(template).config(config), "本文\n", null)) {
            XWPFHeaderFooterPolicy policy = doc.getHeaderFooterPolicy();
            assertThat(policy.getDefaultHeader().getText()).contains("新しいヘッダー").doesNotContain("古い");
            assertThat(doc.getDocument().getBody().getSectPr().isSetTitlePg()).isTrue();
            assertThat(policy.getFirstPageHeader().getText()).isBlank();
            assertThat(doc.getDocument().getBody().getSectPr().sizeOfHeaderReferenceArray()).isEqualTo(2);
        }
    }

    // ---- 表紙 ----

    @Test
    void coverPageFromFrontMatter() throws Exception {
        Md2DocxConfig config = Md2DocxConfig.parse("""
                cover:
                  lines: ["作成者: {author}", "{date}", "{organization}"]
                page:
                  footer: "{page}"
                """);

        try (XWPFDocument doc = convert(config, FRONT_MATTER + "# はじめに\n")) {
            List<XWPFParagraph> ps = doc.getParagraphs();
            assertThat(ps).extracting(XWPFParagraph::getStyle)
                    .containsExactly("Title", "Subtitle", "CoverText", "CoverText", "Heading1");
            assertThat(ps).extracting(XWPFParagraph::getText)
                    .containsExactly("設計書", "第 1 版", "作成者: 山田 太郎", "2026-12-12", "はじめに");
            assertThat(ps.get(0).getSpacingBefore()).isPositive();
            assertThat(ps.get(4).isPageBreak()).isTrue();
            // 表紙にはヘッダー・フッターを出さない
            assertThat(doc.getDocument().getBody().getSectPr().isSetTitlePg()).isTrue();
        }
    }

    @Test
    void coverWithoutTitleWarns() throws Exception {
        ConversionResultHolder holder = new ConversionResultHolder();
        try (XWPFDocument doc = convert(Md2DocxConfig.parse("cover: true\n"), "本文\n", holder)) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle).containsExactly("Title", "Normal");
        }
        assertThat(holder.warnings).singleElement().asString().contains("Cover: no title");
    }

    // ---- 補助 ----

    private static final class ConversionResultHolder {
        final List<String> warnings = new ArrayList<>();
    }

    private static XWPFDocument convert(Md2DocxConfig config, String markdown) throws Exception {
        return convert(config, markdown, null);
    }

    private static XWPFDocument convert(Md2DocxConfig config, String markdown, ConversionResultHolder holder)
            throws Exception {
        return convert(Md2Docx.builder().config(config), markdown, holder);
    }

    private static XWPFDocument convert(Md2Docx.Builder builder, String markdown, ConversionResultHolder holder)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = builder.diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(markdown, out);
        if (holder != null) {
            holder.warnings.addAll(result.warnings());
        }
        return new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
    }

    private static CTStyle style(XWPFDocument doc, String id) {
        return doc.getStyles().getCtStyles().getStyleList().stream()
                .filter(s -> id.equals(s.getStyleId())).findFirst().orElseThrow();
    }
}
