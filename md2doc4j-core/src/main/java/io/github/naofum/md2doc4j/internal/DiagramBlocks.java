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
package io.github.naofum.md2doc4j.internal;

import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.Node;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 図として描画するコードブロック（例: {@code ```mermaid}）に関する処理。
 */
public final class DiagramBlocks {

    private DiagramBlocks() {
    }

    /**
     * コードブロックの info string から言語名を取り出す。
     */
    public static String languageOf(String info) {
        if (info == null || info.isBlank()) {
            return null;
        }
        return info.strip().split("\\s+", 2)[0];
    }

    /**
     * 文書に指定した言語のコードブロック（例: {@code ```mermaid}）があるか。
     */
    public static boolean hasLanguage(Node ast, String language) {
        boolean[] found = new boolean[1];
        ast.accept(new AbstractVisitor() {
            @Override
            public void visit(FencedCodeBlock block) {
                found[0] |= language.equalsIgnoreCase(languageOf(block.getInfo()));
            }
        });
        return found[0];
    }

    /**
     * 文書に、描画エンジンで新たに描画する必要のある図があるか（キャッシュ済みのものは除く）。
     *
     * @param options 描画の設定（{@link DiagramRequest#options()}）
     */
    public static boolean needsRendering(Node ast, DiagramRenderer renderer, Map<String, String> options) {
        return !renderersToPrepare(ast, renderer, options).isEmpty();
    }

    /**
     * 新たに描画する図がある描画エンジン（キャッシュ済みの図だけなら含めない）。言語ごとの振り分けの場合は、
     * 振り分け先の描画エンジンを返す（使わない描画エンジンの読み込みを始めないため）。
     */
    public static Set<DiagramRenderer> renderersToPrepare(Node ast, DiagramRenderer renderer,
                                                          Map<String, String> options) {
        Set<DiagramRenderer> result = new LinkedHashSet<>();
        ast.accept(new AbstractVisitor() {
            @Override
            public void visit(FencedCodeBlock block) {
                String language = languageOf(block.getInfo());
                DiagramRenderer target = renderer instanceof LanguageRoutingRenderer routing
                        ? routing.rendererFor(language) : renderer;
                if (language == null || target == null || result.contains(target) || !target.supports(language)) {
                    return;
                }
                boolean cached = target instanceof CachingDiagramRenderer caching
                        && caching.isCached(new DiagramRequest(language, block.getLiteral(), null, options));
                if (!cached) {
                    result.add(target);
                }
            }
        });
        return result;
    }

    /**
     * 文書にあるが、描画できる描画エンジンがない図の言語（{@link #KNOWN_LANGUAGES} のうち）。
     *
     * @param renderer 描画エンジン（{@code null} なら、文書にある図の言語をすべて返す）
     */
    public static Set<String> unsupportedLanguages(Node ast, DiagramRenderer renderer) {
        Set<String> result = new LinkedHashSet<>();
        ast.accept(new AbstractVisitor() {
            @Override
            public void visit(FencedCodeBlock block) {
                String language = languageOf(block.getInfo());
                if (language == null) {
                    return;
                }
                String key = language.toLowerCase(Locale.ROOT);
                if (KNOWN_LANGUAGES.containsKey(key) && (renderer == null || !renderer.supports(language))) {
                    result.add(KNOWN_LANGUAGES.get(key));
                }
            }
        });
        return result;
    }

    /** 図として扱う言語名（小文字）→ 図の種類（警告の表示に使う）。 */
    public static final Map<String, String> KNOWN_LANGUAGES = Map.of(
            "mermaid", "mermaid", "plantuml", "plantuml", "puml", "plantuml");
}
