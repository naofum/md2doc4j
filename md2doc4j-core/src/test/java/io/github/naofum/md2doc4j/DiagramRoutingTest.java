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

import io.github.naofum.md2doc4j.internal.LanguageRoutingRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 図の言語ごとの描画エンジンの振り分け（Mermaid と PlantUML の混在）。
 */
class DiagramRoutingTest {

    private static final String MIXED = """
            ```mermaid
            graph TD; A-->B;
            ```

            ```plantuml
            A -> B
            ```

            ```puml
            B -> C
            ```
            """;

    @Test
    void eachLanguageIsRenderedByItsRenderer() throws Exception {
        FakeRenderer mermaid = new FakeRenderer("graaljs", Set.of("mermaid"), true);
        FakeRenderer plantuml = new FakeRenderer("plantuml", Set.of("plantuml", "puml"), true);
        Md2Docx converter = Md2Docx.builder().diagramRenderer(LanguageRoutingRenderer.of(List.of(mermaid, plantuml)))
                .diagramCache(Md2Docx.DiagramCache.NONE).build();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = converter.convert(MIXED, out);

        assertThat(result.warnings()).isEmpty();
        assertThat(mermaid.rendered).containsExactly("mermaid");
        assertThat(plantuml.rendered).containsExactly("plantuml", "puml");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("Figure", "Figure", "Figure");
        }
    }

    @Test
    void higherPriorityRendererWinsAndUnavailableOnesAreSkipped() throws Exception {
        FakeRenderer unavailable = new FakeRenderer("graaljs", Set.of("mermaid"), false);
        FakeRenderer mmdc = new FakeRenderer("mmdc", Set.of("mermaid"), true);
        FakeRenderer plantuml = new FakeRenderer("plantuml", Set.of("plantuml"), true);
        LanguageRoutingRenderer routing = LanguageRoutingRenderer.of(List.of(unavailable, mmdc, plantuml));

        assertThat(routing.rendererFor("mermaid")).isSameAs(mmdc);
        assertThat(routing.rendererFor("PlantUML")).isSameAs(plantuml);
        assertThat(routing.rendererFor("graphviz")).isNull();
    }

    @Test
    void availabilityIsCheckedOnlyForLanguagesInTheDocument() throws Exception {
        FakeRenderer mermaid = new FakeRenderer("mmdc", Set.of("mermaid"), true);
        FakeRenderer plantuml = new FakeRenderer("plantuml", Set.of("plantuml"), true);
        Md2Docx converter = Md2Docx.builder().diagramRenderer(LanguageRoutingRenderer.of(List.of(mermaid, plantuml)))
                .diagramCache(Md2Docx.DiagramCache.NONE).build();

        converter.convert("```plantuml\nA -> B\n```\n", new ByteArrayOutputStream());

        // mmdc の利用可否の確認（外部コマンドの起動）は、Mermaid の図がなければ行わない
        assertThat(mermaid.availabilityChecks).isZero();
        assertThat(plantuml.availabilityChecks).isPositive();
    }

    @Test
    void missingRendererIsWarnedPerLanguage() throws Exception {
        FakeRenderer mermaid = new FakeRenderer("graaljs", Set.of("mermaid"), true);
        Md2Docx converter = Md2Docx.builder().diagramRenderer(LanguageRoutingRenderer.of(List.of(mermaid)))
                .diagramCache(Md2Docx.DiagramCache.NONE).build();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ConversionResult result = converter.convert(MIXED, out);

        assertThat(result.warnings()).singleElement().asString()
                .contains("PlantUML").contains("md2doc4j-plantuml");
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out.toByteArray()))) {
            // 2 つのコードブロックの間の Normal は、枠を分けるための小さな段落
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getStyle)
                    .containsExactly("Figure", "SourceCode", "Normal", "SourceCode");
        }
    }

    @Test
    void noRendererAtAllWarnsForEachKind() throws Exception {
        // core 単体のテストでは描画エンジンが登録されていない
        ConversionResult result = Md2Docx.builder().build().convert(MIXED, new ByteArrayOutputStream());

        assertThat(result.warnings()).hasSize(2);
        assertThat(result.warnings().get(0)).contains("Mermaid");
        assertThat(result.warnings().get(1)).contains("PlantUML");
    }

    private static final class FakeRenderer implements DiagramRenderer {

        private final String name;
        private final Set<String> languages;
        private final boolean available;
        final List<String> rendered = new ArrayList<>();
        int availabilityChecks;

        FakeRenderer(String name, Set<String> languages, boolean available) {
            this.name = name;
            this.languages = languages;
            this.available = available;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public boolean supports(String language) {
            return languages.contains(language.toLowerCase(java.util.Locale.ROOT));
        }

        @Override
        public boolean isAvailable() {
            availabilityChecks++;
            return available;
        }

        @Override
        public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
            rendered.add(request.language());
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
