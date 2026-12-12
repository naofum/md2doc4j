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

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Md2DocxTest {

    @Test
    void convertsHeadingsParagraphsAndInlineFormatting() throws Exception {
        String markdown = """
                # タイトル

                本文の**太字**と*斜体*と`code`と~~取消~~。

                ## 節
                """;

        try (XWPFDocument doc = convert(Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build(), markdown)) {
            assertThat(doc.getParagraphs()).hasSize(3);

            XWPFParagraph h1 = doc.getParagraphs().get(0);
            assertThat(h1.getStyle()).isEqualTo("Heading1");
            assertThat(h1.getText()).isEqualTo("タイトル");

            XWPFParagraph body = doc.getParagraphs().get(1);
            assertThat(body.getText()).isEqualTo("本文の太字と斜体とcodeと取消。");
            assertThat(runWithText(body, "太字").isBold()).isTrue();
            assertThat(runWithText(body, "斜体").isItalic()).isTrue();
            assertThat(runWithText(body, "code").getStyle()).isEqualTo("VerbatimChar");
            assertThat(runWithText(body, "取消").isStrikeThrough()).isTrue();

            assertThat(doc.getParagraphs().get(2).getStyle()).isEqualTo("Heading2");
        }
    }

    @Test
    void embedsDiagramFromRenderer() throws Exception {
        String markdown = """
                ```mermaid
                graph TD; A-->B;
                ```
                """;

        try (XWPFDocument doc = convert(Md2Docx.builder().diagramRenderer(new FakeRenderer(false)).build(), markdown)) {
            assertThat(doc.getAllPictures()).hasSize(1);
            assertThat(doc.getParagraphs().get(0).getText()).isEmpty();
        }
    }

    @Test
    void fallsBackToCodeBlockWhenRenderingFails() throws Exception {
        String markdown = """
                ```mermaid
                graph TD; A-->B;
                ```
                """;
        Md2Docx converter = Md2Docx.builder().diagramRenderer(new FakeRenderer(true)).build();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = converter.convert(markdown, out);

        assertThat(result.warnings()).singleElement().asString().contains("fake");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(doc.getAllPictures()).isEmpty();
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("graph TD; A-->B;");
        }
    }

    @Test
    void warnsWhenNoDiagramRendererIsAvailable() throws Exception {
        // core 単体のテストでは描画エンジンが登録されていない
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = Md2Docx.builder().build().convert("```mermaid\ngraph TD; A-->B;\n```\n", out);
        assertThat(result.warnings()).singleElement().asString().contains("No diagram renderer is available");

        ConversionResult none = Md2Docx.builder().diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert("```mermaid\ngraph TD; A-->B;\n```\n", new ByteArrayOutputStream());
        assertThat(none.warnings()).isEmpty();
    }

    @Test
    void strictModeFailsOnWarnings() {
        Md2Docx converter = Md2Docx.builder().diagramRenderer(new FakeRenderer(true)).strict(true).build();

        assertThatThrownBy(() -> converter.convert("```mermaid\nx\n```\n", OutputStream.nullOutputStream()))
                .isInstanceOf(Md2DocxException.class);
    }

    @Test
    void templateBodyIsReplacedAndSectionPropertiesAreKept(@TempDir Path dir) throws Exception {
        Path template = dir.resolve("template.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("テンプレートの本文");
            CTSectPr sectPr = doc.getDocument().getBody().addNewSectPr();
            CTPageSz pageSize = sectPr.addNewPgSz();
            pageSize.setW(BigInteger.valueOf(11906));
            pageSize.setH(BigInteger.valueOf(16838));
            try (OutputStream out = Files.newOutputStream(template)) {
                doc.write(out);
            }
        }
        Path input = dir.resolve("in.md");
        Files.writeString(input, "# 見出し\n");
        Path output = dir.resolve("out/out.docx");

        Md2Docx.builder().template(template).diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);

        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getText).containsExactly("見出し");
            CTSectPr sectPr = doc.getDocument().getBody().getSectPr();
            assertThat(sectPr).isNotNull();
            assertThat(sectPr.getPgSz().getW()).isEqualTo(BigInteger.valueOf(11906));
        }
    }

    private static XWPFDocument convert(Md2Docx converter, String markdown) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        converter.convert(markdown, out);
        return new XWPFDocument(new ByteArrayInputStream(out.toByteArray()));
    }

    private static XWPFRun runWithText(XWPFParagraph paragraph, String text) {
        return paragraph.getRuns().stream()
                .filter(r -> text.equals(r.text()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("run not found: " + text));
    }

    private record FakeRenderer(boolean fail) implements DiagramRenderer {

        @Override
        public String name() {
            return "fake";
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
        public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
            if (fail) {
                throw new DiagramRenderException("fake failure");
            }
            try {
                BufferedImage image = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                return new RenderedDiagram(png.toByteArray(), null, 40, 20);
            } catch (IOException e) {
                throw new DiagramRenderException("unexpected", e);
            }
        }
    }
}
