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

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 図の言語ごとに描画エンジンを選ぶ（Mermaid は GraalJS、PlantUML は PlantUML など）。1 つの文書に複数の言語の図を混在できる。
 *
 * <p>描画エンジンは優先度の高い順に並べて渡す。言語ごとに、それを描画でき、かつ利用可能な最初の描画エンジンを使う。</p>
 */
public final class LanguageRoutingRenderer implements DiagramRenderer {

    private final List<DiagramRenderer> renderers;
    private final Map<String, DiagramRenderer> byLanguage = new ConcurrentHashMap<>();

    private LanguageRoutingRenderer(List<DiagramRenderer> renderers) {
        this.renderers = List.copyOf(renderers);
    }

    /**
     * @param renderers 優先度の高い順の描画エンジン
     * @return 描画エンジンがなければ {@code null}
     */
    public static LanguageRoutingRenderer of(List<DiagramRenderer> renderers) {
        return renderers.isEmpty() ? null : new LanguageRoutingRenderer(renderers);
    }

    /** 振り分け先の描画エンジン（優先度の高い順）。 */
    public List<DiagramRenderer> renderers() {
        return renderers;
    }

    /**
     * 言語を描画する描画エンジン。
     *
     * @return 描画できるものがなければ {@code null}
     */
    public DiagramRenderer rendererFor(String language) {
        if (language == null) {
            return null;
        }
        String key = language.toLowerCase(Locale.ROOT);
        DiagramRenderer cached = byLanguage.get(key);
        if (cached != null) {
            return cached;
        }
        for (DiagramRenderer renderer : renderers) {
            // 利用可否の確認は外部コマンドの起動を伴うことがあるため、その言語の図が出てきたときだけ行う
            if (renderer.supports(language) && renderer.isAvailable()) {
                byLanguage.put(key, renderer);
                return renderer;
            }
        }
        return null;
    }

    @Override
    public String name() {
        return renderers.stream().map(DiagramRenderer::name).collect(Collectors.joining(","));
    }

    @Override
    public boolean supports(String language) {
        return rendererFor(language) != null;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    /** 準備は言語ごとの描画エンジンで行う（{@link DiagramBlocks#renderersToPrepare}）。 */
    @Override
    public void prepare() {
    }

    @Override
    public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
        DiagramRenderer renderer = rendererFor(request.language());
        if (renderer == null) {
            throw new DiagramRenderException("No diagram renderer supports " + request.language());
        }
        return renderer.render(request);
    }
}
