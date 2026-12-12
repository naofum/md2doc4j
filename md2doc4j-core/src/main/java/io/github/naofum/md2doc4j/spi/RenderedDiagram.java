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
package io.github.naofum.md2doc4j.spi;

import java.util.Objects;

/**
 * 描画済みの図。
 *
 * @param png    PNG 画像（必須）
 * @param svg    SVG（任意、{@code null} 可）。Word 2016 以降ではベクター表示に使う
 * @param width  PNG の幅（ピクセル）
 * @param height PNG の高さ（ピクセル）
 */
public record RenderedDiagram(byte[] png, String svg, int width, int height) {

    public RenderedDiagram {
        Objects.requireNonNull(png, "png");
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("width and height must be positive");
        }
    }
}
