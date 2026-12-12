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

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * mermaid.js のレイアウト計算に使う文字幅を AWT で計測する。
 *
 * <p>Batik も AWT のフォントで描画するため、計測と描画の結果が一致しやすい。</p>
 */
final class TextMeasurer {

    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final Set<String> AVAILABLE_FAMILIES = new HashSet<>();

    static {
        for (String family : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT)) {
            AVAILABLE_FAMILIES.add(family.toLowerCase(Locale.ROOT));
        }
    }

    private final Map<String, Font> fonts = new ConcurrentHashMap<>();

    /**
     * @return {@code [width, ascent, descent]}（ピクセル）
     */
    double[] measure(String text, String family, double sizePx, String weight, String style) {
        Font font = font(family, sizePx, weight, style);
        if (text == null || text.isEmpty()) {
            LineMetrics metrics = font.getLineMetrics("M", FRC);
            return new double[] {0, metrics.getAscent(), metrics.getDescent()};
        }
        Rectangle2D bounds = font.getStringBounds(text, FRC);
        LineMetrics metrics = font.getLineMetrics(text, FRC);
        return new double[] {bounds.getWidth(), metrics.getAscent(), metrics.getDescent()};
    }

    private Font font(String family, double sizePx, String weight, String style) {
        String key = family + '|' + sizePx + '|' + weight + '|' + style;
        return fonts.computeIfAbsent(key, k -> {
            int awtStyle = Font.PLAIN;
            if (isBold(weight)) {
                awtStyle |= Font.BOLD;
            }
            if ("italic".equalsIgnoreCase(style) || "oblique".equalsIgnoreCase(style)) {
                awtStyle |= Font.ITALIC;
            }
            return new Font(resolveFamily(family), awtStyle, 1).deriveFont((float) sizePx);
        });
    }

    private static boolean isBold(String weight) {
        if (weight == null) {
            return false;
        }
        if ("bold".equalsIgnoreCase(weight) || "bolder".equalsIgnoreCase(weight)) {
            return true;
        }
        try {
            return Integer.parseInt(weight.trim()) >= 600;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * CSS の font-family リストから、利用可能な最初のフォントを選ぶ。
     */
    static String resolveFamily(String cssFamilies) {
        if (cssFamilies == null) {
            return Font.SANS_SERIF;
        }
        for (String candidate : Arrays.asList(cssFamilies.split(","))) {
            String name = candidate.trim().replaceAll("^[\"']|[\"']$", "");
            switch (name.toLowerCase(Locale.ROOT)) {
                case "sans-serif":
                    return Font.SANS_SERIF;
                case "serif":
                    return Font.SERIF;
                case "monospace":
                    return Font.MONOSPACED;
                default:
                    if (AVAILABLE_FAMILIES.contains(name.toLowerCase(Locale.ROOT))) {
                        return name;
                    }
            }
        }
        return Font.SANS_SERIF;
    }
}
