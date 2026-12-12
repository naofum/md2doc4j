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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class DiagramCacheTest {

    private static final String MARKDOWN = """
            ```mermaid
            graph TD; A-->B;
            ```

            ```mermaid
            graph TD; A-->B;
            ```
            """;

    @Test
    void sameDiagramIsRenderedOnceWithMemoryCache() throws Exception {
        CountingRenderer renderer = new CountingRenderer("v1");
        Md2Docx converter = Md2Docx.builder().diagramRenderer(renderer).build();

        byte[] docx = convert(converter, MARKDOWN);
        convert(converter, MARKDOWN);

        assertThat(renderer.renders.get()).isEqualTo(1);
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            assertThat(doc.getParagraphs().stream().mapToInt(p -> p.getRuns().stream()
                    .mapToInt(r -> r.getEmbeddedPictures().size()).sum()).sum()).isEqualTo(2);
        }
    }

    @Test
    void directoryCacheIsReusedAcrossConverters(@TempDir Path cache) throws Exception {
        CountingRenderer first = new CountingRenderer("v1");
        convert(Md2Docx.builder().diagramRenderer(first).diagramCache(Md2Docx.DiagramCache.directory(cache)).build(),
                MARKDOWN);

        CountingRenderer second = new CountingRenderer("v1");
        convert(Md2Docx.builder().diagramRenderer(second).diagramCache(Md2Docx.DiagramCache.directory(cache)).build(),
                MARKDOWN);

        assertThat(first.renders.get()).isEqualTo(1);
        assertThat(second.renders.get()).isZero();
        assertThat(second.prepares.get()).as("engine is not prepared when everything is cached").isZero();
    }

    @Test
    void differentCacheKeyRendersAgain(@TempDir Path cache) throws Exception {
        convert(Md2Docx.builder().diagramRenderer(new CountingRenderer("v1"))
                .diagramCache(Md2Docx.DiagramCache.directory(cache)).build(), MARKDOWN);

        CountingRenderer updated = new CountingRenderer("v2");
        convert(Md2Docx.builder().diagramRenderer(updated)
                .diagramCache(Md2Docx.DiagramCache.directory(cache)).build(), MARKDOWN);

        assertThat(updated.renders.get()).isEqualTo(1);
    }

    @Test
    void rendererWithoutCacheKeyIsNotCached() throws Exception {
        CountingRenderer renderer = new CountingRenderer(null);
        convert(Md2Docx.builder().diagramRenderer(renderer).build(), MARKDOWN);

        assertThat(renderer.renders.get()).isEqualTo(2);
        assertThat(renderer.prepares.get()).isEqualTo(1);
    }

    @Test
    void cacheCanBeDisabled() throws Exception {
        CountingRenderer renderer = new CountingRenderer("v1");
        convert(Md2Docx.builder().diagramRenderer(renderer).diagramCache(Md2Docx.DiagramCache.NONE).build(), MARKDOWN);

        assertThat(renderer.renders.get()).isEqualTo(2);
    }

    private static byte[] convert(Md2Docx converter, String markdown) throws Md2DocxException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        converter.convert(markdown, out);
        return out.toByteArray();
    }

    private static final class CountingRenderer implements DiagramRenderer {

        final AtomicInteger renders = new AtomicInteger();
        final AtomicInteger prepares = new AtomicInteger();
        private final String cacheKey;

        CountingRenderer(String cacheKey) {
            this.cacheKey = cacheKey;
        }

        @Override
        public String name() {
            return "counting";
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
        public String cacheKey() {
            return cacheKey;
        }

        @Override
        public void prepare() {
            prepares.incrementAndGet();
        }

        @Override
        public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
            renders.incrementAndGet();
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(new BufferedImage(30, 10, BufferedImage.TYPE_INT_RGB), "png", png);
                return new RenderedDiagram(png.toByteArray(), "<svg/>", 30, 10);
            } catch (IOException e) {
                throw new DiagramRenderException("unexpected", e);
            }
        }
    }
}
