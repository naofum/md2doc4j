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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mermaid 描画の速度計測（手動実行用）。
 *
 * <pre>
 * java -cp &lt;test classpath&gt; io.github.naofum.md2doc4j.mermaid.graaljs.MermaidBenchmark [rounds]
 * </pre>
 */
public final class MermaidBenchmark {

    static final Map<String, String> DIAGRAMS = new LinkedHashMap<>();

    static {
        DIAGRAMS.put("flowchart", "flowchart TD\n  A[Markdown] --> B{md2doc4j}\n  B -->|変換| C[Word docx]\n  B --> D[(テンプレート)]\n");
        DIAGRAMS.put("sequence", "sequenceDiagram\n  participant U as ユーザー\n  participant C as CLI\n  U->>C: md2doc4j README.md\n  C-->>U: README.docx\n");
        DIAGRAMS.put("class", "classDiagram\n  class DiagramRenderer {\n    +name() String\n    +render(DiagramRequest) RenderedDiagram\n  }\n  DiagramRenderer <|.. GraalJsMermaidRenderer\n");
        DIAGRAMS.put("state", "stateDiagram-v2\n  [*] --> Parse\n  Parse --> Render\n  Render --> [*]\n");
        DIAGRAMS.put("er", "erDiagram\n  CUSTOMER ||--o{ ORDER : places\n  ORDER ||--|{ LINE_ITEM : contains\n");
        DIAGRAMS.put("gantt", "gantt\n  title 計画\n  dateFormat YYYY-MM-DD\n  section A\n  スパイク :a1, 2026-12-12, 7d\n  最小版 :after a1, 14d\n");
        DIAGRAMS.put("pie", "pie title 内訳\n  \"core\" : 60\n  \"mermaid\" : 30\n  \"cli\" : 10\n");
    }

    private MermaidBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        int rounds = args.length > 0 ? Integer.parseInt(args[0]) : 3;
        String bundle = args.length > 1 ? args[1] : GraalJsMermaidRenderer.MERMAID_BUNDLE;
        System.out.println("java " + System.getProperty("java.vm.name") + " " + System.getProperty("java.version"));

        long t0 = System.nanoTime();
        GraalJsMermaidRenderer renderer = new GraalJsMermaidRenderer("sans-serif", 16, bundle);
        String version = renderer.mermaidVersion();
        System.out.printf("load mermaid %s: %d ms (%s)%n", version, ms(t0), renderer.loadReport());

        for (int round = 1; round <= rounds; round++) {
            long roundStart = System.nanoTime();
            StringBuilder line = new StringBuilder("round " + round + ":");
            for (Map.Entry<String, String> e : DIAGRAMS.entrySet()) {
                long s = System.nanoTime();
                String svg = renderer.renderSvg(new DiagramRequest("mermaid", e.getValue()));
                long svgMs = ms(s);
                s = System.nanoTime();
                renderer.rasterize(svg);
                line.append(String.format(" %s=%d+%d", e.getKey(), svgMs, ms(s)));
            }
            line.append(String.format("  total=%d ms", ms(roundStart)));
            System.out.println(line);
        }
        renderer.close();
    }

    private static long ms(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
