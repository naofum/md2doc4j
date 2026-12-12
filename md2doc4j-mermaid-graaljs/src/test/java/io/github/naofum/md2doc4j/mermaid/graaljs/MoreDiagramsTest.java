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
 * 主要 7 種類以外の図の描画。出力は target/mermaid-more に保存し、目視で確認する。
 */
class MoreDiagramsTest {

    private static final Path OUT = Path.of("target", "mermaid-more");
    private static GraalJsMermaidRenderer renderer;

    @BeforeAll
    static void setUp() throws Exception {
        Files.createDirectories(OUT);
        renderer = new GraalJsMermaidRenderer();
    }

    @AfterAll
    static void tearDown() {
        renderer.close();
    }

    static Stream<String[]> diagrams() {
        return Stream.of(
                new String[] {"flowchart-arrows", """
                        flowchart LR
                          A <--> B
                          B o--o C
                          C x--x D
                          D -.-> E
                          E ==> F
                        """},
                new String[] {"mindmap", """
                        mindmap
                          root((md2doc4j))
                            Markdown
                              GFM
                              脚注
                            Word
                              テンプレート
                            Mermaid
                        """},
                new String[] {"gitGraph", """
                        gitGraph
                          commit
                          branch develop
                          checkout develop
                          commit
                          checkout main
                          merge develop
                          commit
                        """},
                new String[] {"journey", """
                        journey
                          title 文書作成
                          section 執筆
                            Markdown を書く: 5: 作者
                          section 変換
                            docx に変換: 4: 作者, CI
                        """},
                new String[] {"timeline", """
                        timeline
                          title 開発の経緯
                          2026-12 : フェーズ0 : フェーズ1
                          2027-01 : フェーズ2
                        """},
                new String[] {"quadrant", """
                        quadrantChart
                          title 優先度
                          x-axis 低い --> 高い
                          y-axis 小さい --> 大きい
                          quadrant-1 すぐやる
                          quadrant-2 計画する
                          quadrant-3 後回し
                          quadrant-4 任せる
                          SVG埋め込み: [0.8, 0.7]
                          並列描画: [0.3, 0.4]
                        """},
                new String[] {"sankey", """
                        sankey-beta
                        Markdown,core,50
                        core,docx,40
                        core,warnings,10
                        """},
                new String[] {"xychart", """
                        xychart-beta
                          title "描画時間"
                          x-axis [load, render, png]
                          y-axis "ms" 0 --> 5000
                          bar [4200, 1500, 300]
                          line [4200, 1500, 300]
                        """},
                new String[] {"block", """
                        block-beta
                          columns 3
                          a["Markdown"] b["md2doc4j"] c["docx"]
                          a --> b
                          b --> c
                        """},
                new String[] {"architecture", """
                        architecture-beta
                          group app(cloud)[App]
                          service cli(server)[CLI] in app
                          service core(database)[Core] in app
                          cli:R --> L:core
                        """},
                new String[] {"c4", """
                        C4Context
                          title システム構成
                          Person(user, "利用者")
                          System(md2doc4j, "md2doc4j", "Markdown を docx に変換")
                          Rel(user, md2doc4j, "使う")
                        """},
                new String[] {"requirement", """
                        requirementDiagram
                          requirement req1 {
                            id: 1
                            text: Word に変換できること
                            risk: low
                            verifymethod: test
                          }
                          element core {
                            type: library
                          }
                          core - satisfies -> req1
                        """},
                new String[] {"packet", """
                        packet-beta
                          0-15: "Source Port"
                          16-31: "Destination Port"
                          32-63: "Sequence Number"
                        """},
                new String[] {"kanban", """
                        kanban
                          todo[未着手]
                            t1[SVG 埋め込み]
                          doing[作業中]
                            t2[図の確認]
                          done[完了]
                            t3[速度改善]
                        """},
                new String[] {"state-composite", """
                        stateDiagram-v2
                          [*] --> Active
                          state Active {
                            [*] --> Parsing
                            Parsing --> Rendering
                            Rendering --> [*]
                          }
                          Active --> [*]
                          note right of Active : 変換中
                        """},
                new String[] {"sequence-full", """
                        sequenceDiagram
                          autonumber
                          actor U as ユーザー
                          participant C as CLI
                          participant M as Mermaid
                          U->>+C: 変換
                          loop 図ごと
                            C->>+M: render
                            M-->>-C: SVG
                          end
                          alt 成功
                            C-->>U: docx
                          else 失敗
                            C--xU: エラー
                          end
                          Note over U,C: 完了
                        """});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("diagrams")
    void rendersDiagram(String name, String source) throws Exception {
        String svg = renderer.renderSvg(new DiagramRequest("mermaid", source));
        Files.writeString(OUT.resolve(name + ".svg"), svg, StandardCharsets.UTF_8);
        List<String> warnings = new ArrayList<>();
        RenderedDiagram diagram = renderer.rasterize(svg, warnings);
        Files.write(OUT.resolve(name + ".png"), diagram.png());
        Files.writeString(OUT.resolve(name + ".fixed.svg"), diagram.svg(), StandardCharsets.UTF_8);
        System.out.println(name + ": " + diagram.width() + "x" + diagram.height() + " warnings " + warnings);

        assertThat(warnings).isEmpty();
        assertThat(ImageIO.read(new ByteArrayInputStream(diagram.png()))).isNotNull();
        assertThat(diagram.width()).isGreaterThan(20);
        assertThat(diagram.height()).isGreaterThan(20);
    }
}
