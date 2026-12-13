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
package io.github.naofum.md2doc4j.plantuml;

import io.github.naofum.md2doc4j.ConversionResult;
import io.github.naofum.md2doc4j.Md2Docx;
import io.github.naofum.md2doc4j.Md2DocxConfig;
import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PlantUML の描画。出力は target/plantuml に保存し、目視で確認する。
 */
class PlantUmlRendererTest {

    private static final Path OUT = Path.of("target", "plantuml");

    /** 主な図の種類（名前, ソース） */
    static Stream<String[]> diagrams() {
        return Stream.of(
                new String[] {"sequence", """
                        @startuml
                        actor 利用者
                        利用者 -> システム: ログイン
                        システム --> 利用者: 結果
                        @enduml
                        """},
                new String[] {"class", """
                        class 注文 {
                          +番号: String
                          +合計(): int
                        }
                        class 明細
                        注文 "1" *-- "many" 明細
                        """},
                new String[] {"usecase", """
                        left to right direction
                        actor User
                        rectangle System {
                          usecase Login
                          usecase Logout
                        }
                        User --> Login
                        User --> Logout
                        """},
                new String[] {"activity", """
                        start
                        :入力;
                        if (正しい?) then (yes)
                          :保存;
                        else (no)
                          :エラー;
                        endif
                        stop
                        """},
                new String[] {"state", """
                        [*] --> 待機
                        待機 --> 処理中 : 開始
                        処理中 --> [*] : 完了
                        """},
                new String[] {"component", """
                        [Web] --> [API]
                        [API] --> [DB]
                        """},
                new String[] {"mindmap", """
                        @startmindmap
                        * md2doc4j
                        ** Markdown
                        ** Word
                        @endmindmap
                        """},
                new String[] {"gantt", """
                        @startgantt
                        [設計] lasts 5 days
                        [実装] lasts 10 days
                        [実装] starts at [設計]'s end
                        @endgantt
                        """},
                new String[] {"wbs", """
                        @startwbs
                        * 計画
                        ** 設計
                        ** 実装
                        @endwbs
                        """},
                new String[] {"json", """
                        @startjson
                        {"name": "md2doc4j", "modules": ["core", "plantuml"]}
                        @endjson
                        """});
    }

    @BeforeAll
    static void createOutputDirectory() throws Exception {
        Files.createDirectories(OUT);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("diagrams")
    void rendersDiagramAsPngAndSvg(String name, String source) throws Exception {
        RenderedDiagram diagram = new PlantUmlRenderer().render(new DiagramRequest("plantuml", source));

        BufferedImage png = ImageIO.read(new ByteArrayInputStream(diagram.png()));
        assertThat(png).isNotNull();
        // PNG は表示の大きさの 2 倍
        assertThat(png.getWidth()).isBetween(diagram.width() * 2 - 4, diagram.width() * 2 + 4);
        assertThat(diagram.svg()).startsWith("<svg").doesNotContain("plantuml-src").doesNotContain("<?plantuml");
        Files.write(OUT.resolve(name + ".png"), diagram.png());
        Files.writeString(OUT.resolve(name + ".svg"), diagram.svg(), StandardCharsets.UTF_8);
    }

    @Test
    void pumlLanguageAndThemeFromOptions() throws Exception {
        PlantUmlRenderer renderer = new PlantUmlRenderer();
        assertThat(renderer.supports("puml")).isTrue();
        assertThat(renderer.supports("PlantUML")).isTrue();
        assertThat(renderer.supports("mermaid")).isFalse();
        assertThat(renderer.cacheKey()).startsWith("plantuml/1.2026");

        RenderedDiagram plain = renderer.render(new DiagramRequest("puml", "A -> B: こんにちは"));
        RenderedDiagram themed = renderer.render(new DiagramRequest("puml", "A -> B: こんにちは", null,
                Map.of("plantuml.theme", "cerulean", "plantuml.fontFamily", "Meiryo")));

        assertThat(plain.svg()).contains("こんにちは");
        assertThat(themed.svg()).contains("Meiryo").isNotEqualTo(plain.svg());
    }

    @Test
    void syntaxErrorReportsLineOfOriginalSource() {
        DiagramRequest request = new DiagramRequest("plantuml", "@startuml\nAlice -> Bob\nclass {\n@enduml\n");

        assertThatThrownBy(() -> new PlantUmlRenderer().render(request))
                .isInstanceOf(DiagramRenderException.class)
                .hasMessageContaining("PlantUML syntax error at line 3");
    }

    @Test
    void convertsMarkdownWithPlantUmlAndFallsBackOnErrors() throws Exception {
        String markdown = """
                # PlantUML

                ```plantuml
                Alice -> Bob: hello
                ```

                ```puml
                class {
                ```
                """;
        Md2DocxConfig config = Md2DocxConfig.parse("diagram:\n  plantuml:\n    theme: cerulean\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        ConversionResult result = Md2Docx.builder().config(config).build().convert(markdown, out);

        assertThat(result.warnings()).singleElement().asString()
                .contains("Failed to render puml diagram with plantuml").contains("syntax error");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(doc.getAllPictures()).extracting(XWPFPictureData::suggestFileExtension)
                    .containsExactlyInAnyOrder("png", "svg");
            List<String> styles = doc.getParagraphs().stream().map(XWPFParagraph::getStyle).toList();
            assertThat(styles).containsExactly("Heading1", "Figure", "SourceCode");
        }
        Files.write(OUT.resolve("markdown.docx"), out.toByteArray());
    }
}
