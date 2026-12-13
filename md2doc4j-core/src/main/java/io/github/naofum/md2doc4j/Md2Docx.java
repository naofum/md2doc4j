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

import io.github.naofum.md2doc4j.internal.CachingDiagramRenderer;
import io.github.naofum.md2doc4j.internal.DiagramBlocks;
import io.github.naofum.md2doc4j.internal.DiagramRenderers;
import io.github.naofum.md2doc4j.internal.DocumentFormatter;
import io.github.naofum.md2doc4j.internal.DocxRenderer;
import io.github.naofum.md2doc4j.internal.FrontMatter;
import io.github.naofum.md2doc4j.internal.LanguageRoutingRenderer;
import io.github.naofum.md2doc4j.internal.MarkdownParsers;
import io.github.naofum.md2doc4j.internal.RenderOptions;
import io.github.naofum.md2doc4j.internal.StyleResolver;
import io.github.naofum.md2doc4j.internal.TemplateLoader;
import io.github.naofum.md2doc4j.internal.TextTemplate;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.commonmark.node.Node;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Markdown を Word の docx に変換する。
 *
 * <pre>{@code
 * Md2Docx.builder()
 *         .template(Path.of("template.docx"))
 *         .build()
 *         .convert(Path.of("README.md"), Path.of("README.docx"));
 * }</pre>
 *
 * <p>インスタンスは不変で、複数スレッドから利用できる。</p>
 */
public final class Md2Docx {

    /** 図の描画を行わないことを表す描画エンジン名。 */
    public static final String RENDERER_NONE = "none";

    private final Path template;
    private final Path baseDirectory;
    private final String diagramRendererName;
    private final DiagramRenderer diagramRenderer;
    private final DiagramCache diagramCache;
    private final Md2DocxConfig config;
    private final boolean strict;
    private DiagramRenderer resolvedRenderer;
    private boolean rendererResolved;

    private Md2Docx(Builder builder) {
        this.template = builder.template;
        this.baseDirectory = builder.baseDirectory;
        this.diagramRendererName = builder.diagramRendererName;
        this.diagramRenderer = builder.diagramRenderer;
        this.diagramCache = builder.diagramCache;
        this.config = builder.config;
        this.strict = builder.strict;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Markdown ファイルを docx ファイルに変換する。出力先の親ディレクトリがなければ作成する。
     */
    public ConversionResult convert(Path input, Path output) throws Md2DocxException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(output, "output");
        String markdown;
        try {
            markdown = Files.readString(input, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Md2DocxException("Failed to read " + input, e);
        }
        Path base = baseDirectory != null ? baseDirectory : input.toAbsolutePath().getParent();
        try {
            Path parent = output.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(output)) {
                return convert(markdown, base, out);
            }
        } catch (IOException e) {
            throw new Md2DocxException("Failed to write " + output, e);
        }
    }

    /**
     * Markdown 文字列を docx としてストリームに書き出す。ストリームは閉じない。
     */
    public ConversionResult convert(String markdown, OutputStream output) throws Md2DocxException {
        Path base = baseDirectory != null ? baseDirectory : Path.of("").toAbsolutePath();
        return convert(markdown, base, output);
    }

    private ConversionResult convert(String markdown, Path base, OutputStream output) throws Md2DocxException {
        Objects.requireNonNull(markdown, "markdown");
        Objects.requireNonNull(output, "output");
        List<String> warnings = new ArrayList<>(config.warnings());
        FrontMatter frontMatter = FrontMatter.parse(markdown, warnings);
        Node ast = MarkdownParsers.create().parse(frontMatter.markdown());
        DiagramRenderer renderer = resolveDiagramRenderer();
        boolean noneRequested = diagramRenderer == null && RENDERER_NONE.equals(diagramRendererName);
        if (!noneRequested) {
            for (String kind : DiagramBlocks.unsupportedLanguages(ast, renderer)) {
                warnings.add(kind.equals("plantuml")
                        ? "No diagram renderer is available for PlantUML; PlantUML diagrams are shown as code "
                        + "(add md2doc4j-plantuml and net.sourceforge.plantuml:plantuml-asl to the classpath; "
                        + "for the CLI, put plantuml-asl-<version>.jar in lib/)"
                        : "No diagram renderer is available; Mermaid diagrams are shown as code "
                        + "(the built-in renderer requires Java 21 or later, or install mermaid-cli 'mmdc')");
            }
        }
        if (renderer != null) {
            // 描画エンジンの読み込み（数秒かかることがある）を、テンプレートの読み込みや本文の生成と並行して進める
            DiagramBlocks.renderersToPrepare(ast, renderer, config.diagramOptions()).forEach(DiagramRenderer::prepare);
        }
        Map<String, String> values = TextTemplate.values(frontMatter.data(), LocalDate.now().toString());
        RenderOptions options = new RenderOptions(config.styleOverrides(), config::alertLabel,
                config.markdownLinksToDocx(), config.embedSvg(), config.diagramOptions(), config.tocOptions(),
                config.pageBreakBeforeHeading(), config.frontMatterTitle() ? frontMatter.title() : null,
                config.coverOptions(values, warnings), config.headingNumbers());
        try (XWPFDocument document = TemplateLoader.load(template, warnings)) {
            DocumentFormatter.apply(document, config.formatOptions(),
                    new StyleResolver(document, config.styleOverrides()), values, warnings);
            if (config.frontMatterProperties()) {
                frontMatter.applyTo(document, warnings);
            }
            new DocxRenderer(document, base, renderer, warnings, options).render(ast);
            if (strict && !warnings.isEmpty()) {
                throw new Md2DocxException("Conversion produced warnings: " + warnings);
            }
            document.write(output);
        } catch (IOException e) {
            throw new Md2DocxException("Failed to generate docx: " + e.getMessage(), e);
        }
        return new ConversionResult(warnings);
    }

    /**
     * 描画エンジンは最初の変換時に一度だけ決定し、以降の変換で再利用する（エンジンの読み込みを繰り返さない）。
     *
     * <p>名前もインスタンスも指定しない場合は、検出したすべての描画エンジンを言語ごとに振り分けて使う
     * （Mermaid と PlantUML の混在）。名前かインスタンスを指定した場合は、それだけを使う。</p>
     */
    private synchronized DiagramRenderer resolveDiagramRenderer() throws Md2DocxException {
        if (!rendererResolved) {
            DiagramRenderer renderer;
            if (diagramRenderer != null) {
                renderer = cached(diagramRenderer);
            } else if (RENDERER_NONE.equals(diagramRendererName)) {
                renderer = null;
            } else if (diagramRendererName != null) {
                renderer = cached(DiagramRenderers.select(diagramRendererName));
            } else {
                renderer = LanguageRoutingRenderer.of(
                        DiagramRenderers.discover().stream().map(this::cached).toList());
            }
            resolvedRenderer = renderer;
            rendererResolved = true;
        }
        return resolvedRenderer;
    }

    /** 描画エンジンごとにキャッシュする（キャッシュのキーは描画エンジンごとに異なるため）。 */
    private DiagramRenderer cached(DiagramRenderer renderer) {
        return renderer == null || diagramCache == DiagramCache.NONE ? renderer
                : new CachingDiagramRenderer(renderer, diagramCache.directory());
    }

    /**
     * 図の描画結果のキャッシュ方法。
     *
     * @param directory 保存先。{@code null} ならメモリのみ
     */
    public record DiagramCache(Path directory) {

        /** キャッシュしない。 */
        public static final DiagramCache NONE = new DiagramCache(null);

        /** 同じインスタンスでの変換中だけメモリにキャッシュする（既定）。 */
        public static DiagramCache memory() {
            return new DiagramCache(null);
        }

        /** ディレクトリに保存し、次回以降の実行でも再利用する。 */
        public static DiagramCache directory(Path directory) {
            return new DiagramCache(Objects.requireNonNull(directory, "directory"));
        }
    }

    public static final class Builder {

        private Path template;
        private Path baseDirectory;
        private String diagramRendererName;
        private DiagramRenderer diagramRenderer;
        private DiagramCache diagramCache = DiagramCache.memory();
        private Md2DocxConfig config = Md2DocxConfig.defaults();
        private boolean strict;

        private Builder() {
        }

        /**
         * テンプレート（.docx / .dotx）。省略時は内蔵テンプレート。
         */
        public Builder template(Path template) {
            this.template = template;
            return this;
        }

        /**
         * 相対パスの画像などを解決する基準ディレクトリ。省略時は入力ファイルのディレクトリ。
         */
        public Builder baseDirectory(Path baseDirectory) {
            this.baseDirectory = baseDirectory;
            return this;
        }

        /**
         * 使用する描画エンジンの名前（{@link DiagramRenderer#name()}）。
         * {@value #RENDERER_NONE} で図を描画しない。省略時は利用可能なものを自動選択する。
         */
        public Builder diagramRenderer(String name) {
            this.diagramRendererName = name;
            return this;
        }

        /**
         * 使用する描画エンジンのインスタンスを直接指定する。
         */
        public Builder diagramRenderer(DiagramRenderer renderer) {
            this.diagramRenderer = renderer;
            return this;
        }

        /**
         * 図の描画結果のキャッシュ。既定は {@link DiagramCache#memory()}。
         * {@link DiagramCache#directory(Path)} を指定すると、同じ図を次回以降の実行で描画し直さない。
         */
        public Builder diagramCache(DiagramCache cache) {
            this.diagramCache = Objects.requireNonNull(cache, "cache");
            return this;
        }

        /**
         * 変換の設定（スタイルの対応付けなど）。{@link Md2DocxConfig#load(Path)} で YAML から読み込める。
         */
        public Builder config(Md2DocxConfig config) {
            this.config = Objects.requireNonNull(config, "config");
            return this;
        }

        /**
         * {@code true} のとき、警告が発生したら例外とする。
         */
        public Builder strict(boolean strict) {
            this.strict = strict;
            return this;
        }

        public Md2Docx build() {
            return new Md2Docx(this);
        }
    }
}
