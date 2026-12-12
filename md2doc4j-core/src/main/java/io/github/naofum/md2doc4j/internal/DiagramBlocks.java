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

import java.util.Map;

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
        boolean[] found = new boolean[1];
        ast.accept(new AbstractVisitor() {
            @Override
            public void visit(FencedCodeBlock block) {
                if (found[0]) {
                    return;
                }
                String language = languageOf(block.getInfo());
                if (language != null && renderer.supports(language)) {
                    found[0] = !(renderer instanceof CachingDiagramRenderer caching)
                            || !caching.isCached(new DiagramRequest(language, block.getLiteral(), null, options));
                }
            }
        });
        return found[0];
    }
}
