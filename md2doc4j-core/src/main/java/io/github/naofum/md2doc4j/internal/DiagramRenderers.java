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

import io.github.naofum.md2doc4j.Md2DocxException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

/**
 * ServiceLoader で {@link DiagramRenderer} を検出・選択する。
 */
public final class DiagramRenderers {

    private static final Logger LOG = LoggerFactory.getLogger(DiagramRenderers.class);

    private DiagramRenderers() {
    }

    /**
     * 登録された描画エンジンを優先度順に返す。読み込めない実装（例: Java 17 上の Java 21 向けモジュール）は無視する。
     */
    public static List<DiagramRenderer> discover() {
        List<DiagramRenderer> renderers = new ArrayList<>();
        Iterator<DiagramRenderer> it =
                ServiceLoader.load(DiagramRenderer.class, DiagramRenderers.class.getClassLoader()).iterator();
        while (true) {
            try {
                if (!it.hasNext()) {
                    break;
                }
                renderers.add(it.next());
            } catch (ServiceConfigurationError | LinkageError e) {
                LOG.debug("Skipping diagram renderer that cannot be loaded", e);
            }
        }
        renderers.sort(Comparator.comparingInt(DiagramRenderer::priority).reversed());
        return renderers;
    }

    /**
     * 名前で描画エンジンを選ぶ。{@code name} が {@code null} なら利用可能なもののうち優先度が最も高いものを返す。
     *
     * @return 描画エンジン。自動選択で見つからない場合は {@code null}
     * @throws Md2DocxException 名前を指定したが見つからない、または利用できない場合
     */
    public static DiagramRenderer select(String name) throws Md2DocxException {
        List<DiagramRenderer> renderers = discover();
        if (name == null) {
            return renderers.stream().filter(DiagramRenderer::isAvailable).findFirst().orElse(null);
        }
        for (DiagramRenderer renderer : renderers) {
            if (renderer.name().equals(name)) {
                if (!renderer.isAvailable()) {
                    throw new Md2DocxException("Diagram renderer is not available: " + name);
                }
                return renderer;
            }
        }
        throw new Md2DocxException("Diagram renderer not found: " + name + " (available: "
                + renderers.stream().map(DiagramRenderer::name).collect(Collectors.joining(", ")) + ")");
    }
}
