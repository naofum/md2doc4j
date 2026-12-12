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

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CSS3 の色表記（rgb / rgba / hsl / hsla）を Batik（CSS2）が解釈できる {@code #rrggbb} に変換する。
 */
final class CssColors {

    /** 色の関数呼び出し（引数の妥当性は {@link #parse} で確認する）。 */
    static final Pattern FUNCTION = Pattern.compile("(?i)\\b(rgba?|hsla?)\\(([^()]*)\\)");
    private static final Pattern NUMBER = Pattern.compile("^([-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:e[-+]?\\d+)?)(%|deg)?$",
            Pattern.CASE_INSENSITIVE);
    /** 透明度を別のプロパティで指定できる色のプロパティ。 */
    static final Map<String, String> OPACITY_PROPERTY = Map.of(
            "fill", "fill-opacity", "stroke", "stroke-opacity", "stop-color", "stop-opacity",
            "flood-color", "flood-opacity");

    private CssColors() {
    }

    /**
     * @param hex   {@code #rrggbb}
     * @param alpha 不透明度（0〜1）
     */
    record Color(String hex, double alpha) {
    }

    /**
     * 色の関数呼び出しを解析する。数値として解釈できない（{@code NaN} など）場合は {@code null}。
     */
    static Color parse(String function, String arguments) {
        String[] parts = arguments.trim().split("\\s*[,/]\\s*|\\s+");
        if (parts.length < 3 || parts.length > 4) {
            return null;
        }
        double[] v = new double[parts.length];
        boolean[] percent = new boolean[parts.length];
        for (int i = 0; i < parts.length; i++) {
            Matcher m = NUMBER.matcher(parts[i]);
            if (!m.matches()) {
                return null;
            }
            v[i] = Double.parseDouble(m.group(1));
            percent[i] = "%".equals(m.group(2));
            if (Double.isNaN(v[i]) || Double.isInfinite(v[i])) {
                return null;
            }
        }
        double alpha = 1;
        if (parts.length == 4) {
            alpha = percent[3] ? v[3] / 100.0 : v[3];
        }
        int[] rgb;
        if (function.toLowerCase(Locale.ROOT).startsWith("rgb")) {
            rgb = new int[] {channel(v[0], percent[0]), channel(v[1], percent[1]), channel(v[2], percent[2])};
        } else {
            rgb = hslToRgb(v[0], v[1] / 100.0, v[2] / 100.0);
        }
        return new Color(String.format("#%02x%02x%02x", rgb[0], rgb[1], rgb[2]), Math.max(0, Math.min(1, alpha)));
    }

    /** 文字列中にある、解釈できない色の関数呼び出しがあるか（NaN など）。 */
    static boolean hasInvalid(String text) {
        Matcher m = FUNCTION.matcher(text);
        while (m.find()) {
            if (parse(m.group(1), m.group(2)) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * 色の関数呼び出しを {@code #rrggbb} に置き換える（透明度は失われる）。解釈できないものはそのまま。
     */
    static String replaceAll(String text) {
        if (text == null || text.indexOf('(') < 0) {
            return text;
        }
        Matcher m = FUNCTION.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Color color = parse(m.group(1), m.group(2));
            m.appendReplacement(sb, Matcher.quoteReplacement(color != null ? color.hex() : m.group()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static int channel(double v, boolean percent) {
        double value = percent ? v * 255.0 / 100.0 : v;
        return clamp((int) Math.round(value));
    }

    static int[] hslToRgb(double hue, double saturation, double lightness) {
        double h = ((hue % 360) + 360) % 360 / 360.0;
        double s = Math.max(0, Math.min(1, saturation));
        double l = Math.max(0, Math.min(1, lightness));
        if (s == 0) {
            int v = clamp((int) Math.round(l * 255));
            return new int[] {v, v, v};
        }
        double q = l < 0.5 ? l * (1 + s) : l + s - l * s;
        double p = 2 * l - q;
        return new int[] {
                clamp((int) Math.round(hue2rgb(p, q, h + 1.0 / 3) * 255)),
                clamp((int) Math.round(hue2rgb(p, q, h) * 255)),
                clamp((int) Math.round(hue2rgb(p, q, h - 1.0 / 3) * 255))};
    }

    private static double hue2rgb(double p, double q, double t) {
        if (t < 0) {
            t += 1;
        }
        if (t > 1) {
            t -= 1;
        }
        if (t < 1.0 / 6) {
            return p + (q - p) * 6 * t;
        }
        if (t < 1.0 / 2) {
            return q;
        }
        if (t < 2.0 / 3) {
            return p + (q - p) * (2.0 / 3 - t) * 6;
        }
        return p;
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
