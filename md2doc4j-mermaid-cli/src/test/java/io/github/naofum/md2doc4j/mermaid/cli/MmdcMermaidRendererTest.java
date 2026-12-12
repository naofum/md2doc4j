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
package io.github.naofum.md2doc4j.mermaid.cli;

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MmdcMermaidRendererTest {

    @Test
    void supportsMermaidOnly() {
        MmdcMermaidRenderer renderer = new MmdcMermaidRenderer();
        assertThat(renderer.supports("mermaid")).isTrue();
        assertThat(renderer.supports("plantuml")).isFalse();
    }

    @Test
    void passesThemeAndFontToMmdc() {
        DiagramRequest request = new DiagramRequest("mermaid", "graph TD; A-->B", null,
                Map.of(DiagramRequest.THEME, "forest", DiagramRequest.FONT_FAMILY, "Meiryo, \"x\"",
                        DiagramRequest.FONT_SIZE, "14"));

        String[] args = MmdcMermaidRenderer.arguments(request, Path.of("in.mmd"), Path.of("out.png"), Path.of("c.json"),
                Path.of("p.json"));

        assertThat(args).containsSequence("-t", "forest").containsSequence("-c", "c.json").containsSequence("-s", "2")
                .containsSequence("-p", "p.json");
        assertThat(MmdcMermaidRenderer.puppeteerJson(Path.of("C:/b/chrome-headless-shell.exe")))
                .contains("\"headless\":\"shell\"").contains("chrome-headless-shell.exe");
        assertThat(MmdcMermaidRenderer.configJson(request))
                .contains("\"fontFamily\":\"Meiryo, \\\"x\\\"\"")
                .contains("\"fontSize\":\"14px\"")
                .contains("\"layout\":\"dagre\"");
    }

    @Test
    void rendersFlowchartWhenMmdcIsInstalled() throws Exception {
        MmdcMermaidRenderer renderer = new MmdcMermaidRenderer();
        assumeTrue(renderer.isAvailable(), "mmdc is not installed");

        RenderedDiagram diagram;
        try {
            diagram = renderer.render(new DiagramRequest("mermaid", "graph TD\n  A-->B\n"));
        } catch (DiagramRenderException e) {
            assumeTrue(!e.getMessage().contains("headless browser"), "mmdc has no headless browser installed");
            throw e;
        }

        assertThat(diagram.png()).isNotEmpty();
        assertThat(diagram.width()).isPositive();
    }
}
