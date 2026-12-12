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

import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * フェーズ0: 主要な図を Java 内で SVG / PNG に描画できるかの検証。
 * 出力は target/mermaid-spike に保存し、目視で確認する。
 */
class MermaidRenderingTest {

    private static final Path OUT = Path.of("target", "mermaid-spike");
    private static GraalJsMermaidRenderer renderer;

    @BeforeAll
    static void setUp() throws Exception {
        Files.createDirectories(OUT);
        renderer = new GraalJsMermaidRenderer();
        long start = System.nanoTime();
        System.out.println("mermaid " + renderer.mermaidVersion() + " loaded in " + millis(start) + " ms");
    }

    @AfterAll
    static void tearDown() {
        renderer.close();
    }

    static Stream<String[]> diagrams() {
        return Stream.of(
                new String[] {"flowchart", """
                        flowchart TD
                          A[Markdown] --> B{md2doc4j}
                          B -->|変換| C[Word docx]
                          B --> D[(テンプレート)]
                        """},
                new String[] {"sequence", """
                        sequenceDiagram
                          participant U as ユーザー
                          participant C as CLI
                          U->>C: md2doc4j README.md
                          C-->>U: README.docx
                        """},
                new String[] {"class", """
                        classDiagram
                          class DiagramRenderer {
                            +name() String
                            +render(DiagramRequest) RenderedDiagram
                          }
                          DiagramRenderer <|.. GraalJsMermaidRenderer
                        """},
                new String[] {"state", """
                        stateDiagram-v2
                          [*] --> Parse
                          Parse --> Render
                          Render --> [*]
                        """},
                new String[] {"er", """
                        erDiagram
                          CUSTOMER ||--o{ ORDER : places
                          ORDER ||--|{ LINE_ITEM : contains
                        """},
                new String[] {"gantt", """
                        gantt
                          title 計画
                          dateFormat YYYY-MM-DD
                          section フェーズ0
                          スパイク :a1, 2026-12-12, 7d
                          section フェーズ1
                          最小版 :after a1, 14d
                        """},
                new String[] {"pie", """
                        pie title 内訳
                          "core" : 60
                          "mermaid" : 30
                          "cli" : 10
                        """});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("diagrams")
    void rendersDiagram(String name, String source) throws Exception {
        long start = System.nanoTime();
        String svg = renderer.renderSvg(new DiagramRequest("mermaid", source));
        long svgMillis = millis(start);
        Files.writeString(OUT.resolve(name + ".svg"), svg, StandardCharsets.UTF_8);

        start = System.nanoTime();
        List<String> warnings = new ArrayList<>();
        RenderedDiagram diagram = renderer.rasterize(svg, warnings);
        System.out.println(name + ": " + diagram.width() + "x" + diagram.height()
                + " svg " + svgMillis + " ms, png " + millis(start) + " ms, warnings " + warnings);
        Files.write(OUT.resolve(name + ".png"), diagram.png());
        Files.writeString(OUT.resolve(name + ".fixed.svg"), diagram.svg(), StandardCharsets.UTF_8);

        assertThat(warnings).isEmpty();

        assertThat(diagram.svg()).startsWith("<svg");
        assertThat(ImageIO.read(new ByteArrayInputStream(diagram.png()))).isNotNull();
        assertThat(diagram.width()).isGreaterThan(20);
        assertThat(diagram.height()).isGreaterThan(20);
    }

    private static long millis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
