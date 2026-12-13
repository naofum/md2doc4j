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
package io.github.naofum.md2doc4j.mermaid.graaljs;

import io.github.naofum.md2doc4j.ConversionResult;
import io.github.naofum.md2doc4j.Md2Docx;
import io.github.naofum.md2doc4j.Md2DocxConfig;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ServiceLoader で検出された GraalJS 描画エンジンにより、Mermaid が docx に画像として埋め込まれること。
 */
class Md2DocxMermaidIntegrationTest {

    private static final String MARKDOWN = """
            # 構成

            ```mermaid
            flowchart LR
              A[Markdown] --> B[docx]
            ```
            """;

    @Test
    void embedsMermaidDiagramAsPngWithSvg(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("doc.md");
        Files.writeString(input, MARKDOWN);
        Path output = dir.resolve("doc.docx");

        ConversionResult result = Md2Docx.builder().build().convert(input, output);

        assertThat(result.warnings()).isEmpty();
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getAllPictures()).extracting(XWPFPictureData::suggestFileExtension)
                    .containsExactlyInAnyOrder("png", "svg");
            String xml = doc.getDocument().xmlText();
            assertThat(xml).contains("{96DAC541-7B7A-43D3-8B79-37D633B846F1}").contains("svgBlip");
        }
        // 目視確認用の保存先（他のテストに頼らず、ここで作る。テストの実行順は OS によって変わる）
        Path saved = Files.createDirectories(Path.of("target", "mermaid-spike")).resolve("integration.docx");
        Files.copy(output, saved, StandardCopyOption.REPLACE_EXISTING);
    }

    @Test
    void mermaidAndPlantUmlCanBeMixed(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("mixed.md");
        Files.writeString(input, MARKDOWN + """

                ```plantuml
                Alice -> Bob: こんにちは
                ```
                """);
        Path output = dir.resolve("mixed.docx");

        ConversionResult result = Md2Docx.builder().build().convert(input, output);

        assertThat(result.warnings()).isEmpty();
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getAllPictures()).extracting(XWPFPictureData::suggestFileExtension)
                    .containsExactlyInAnyOrder("png", "svg", "png", "svg");
            assertThat(doc.getAllPictures()).filteredOn(p -> p.suggestFileExtension().equals("svg"))
                    .extracting(p -> new String(p.getData(), java.nio.charset.StandardCharsets.UTF_8))
                    .anySatisfy(svg -> assertThat(svg).contains("こんにちは"))
                    .anySatisfy(svg -> assertThat(svg).contains("Markdown"));
        }
        Path saved = Files.createDirectories(Path.of("target", "mermaid-spike")).resolve("mixed.docx");
        Files.copy(output, saved, StandardCopyOption.REPLACE_EXISTING);
    }

    @Test
    void svgCanBeDisabledAndThemeIsApplied(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("doc.md");
        Files.writeString(input, MARKDOWN);
        Path output = dir.resolve("doc.docx");
        Md2DocxConfig config = Md2DocxConfig.builder().embedSvg(false).diagramOption("theme", "forest").build();

        ConversionResult result = Md2Docx.builder().config(config).build().convert(input, output);

        assertThat(result.warnings()).isEmpty();
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getAllPictures()).extracting(XWPFPictureData::suggestFileExtension).containsExactly("png");
        }
    }
}
