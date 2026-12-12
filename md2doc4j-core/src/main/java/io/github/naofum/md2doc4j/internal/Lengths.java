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

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 設定ファイルの長さ・用紙サイズ・色の値を解釈する。
 */
public final class Lengths {

    private static final Pattern LENGTH = Pattern.compile("(?i)\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(mm|cm|in|pt|twip)?\\s*");
    private static final Pattern COLOR = Pattern.compile("#?([0-9A-Fa-f]{6})");
    private static final Pattern SIZE = Pattern.compile("(?i)\\s*(.+?)\\s*[x×]\\s*(.+?)\\s*");

    /** 用紙の名前（小文字）→ 縦置きの幅・高さ（twip）。B4 / B5 は JIS。 */
    private static final Map<String, int[]> PAPERS = Map.of(
            "a3", new int[] {mm(297), mm(420)},
            "a4", new int[] {mm(210), mm(297)},
            "a5", new int[] {mm(148), mm(210)},
            "b4", new int[] {mm(257), mm(364)},
            "b5", new int[] {mm(182), mm(257)},
            "letter", new int[] {12240, 15840},
            "legal", new int[] {12240, 20160});

    private Lengths() {
    }

    /**
     * 長さを twip（1/20 ポイント）にする。単位は mm / cm / in / pt / twip。数値だけなら mm。
     *
     * @throws IllegalArgumentException 解釈できない場合
     */
    public static int twips(Object value) {
        if (value instanceof Number n) {
            return mm(n.doubleValue());
        }
        Matcher m = value == null ? null : LENGTH.matcher(value.toString());
        if (m == null || !m.matches()) {
            throw new IllegalArgumentException("invalid length '" + value + "' (e.g. 25mm, 2.5cm, 1in, 72pt)");
        }
        double v = Double.parseDouble(m.group(1));
        String unit = m.group(2) == null ? "mm" : m.group(2).toLowerCase(Locale.ROOT);
        double twips = switch (unit) {
            case "cm" -> v * 10 * 1440 / 25.4;
            case "in" -> v * 1440;
            case "pt" -> v * 20;
            case "twip" -> v;
            default -> v * 1440 / 25.4;
        };
        return (int) Math.round(twips);
    }

    /**
     * 文字の大きさをポイントにする（{@code 10.5}, {@code "10.5pt"}）。
     */
    public static double points(Object value) {
        if (value instanceof Number n && n.doubleValue() > 0) {
            return n.doubleValue();
        }
        String s = value == null ? "" : value.toString().trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("pt")) {
            s = s.substring(0, s.length() - 2).trim();
        }
        try {
            double v = Double.parseDouble(s);
            if (v > 0) {
                return v;
            }
        } catch (NumberFormatException e) {
            // 下で例外にする
        }
        throw new IllegalArgumentException("invalid font size '" + value + "' (e.g. 10.5 or 10.5pt)");
    }

    /** 色（{@code 1F4E79} / {@code #1F4E79}）を 16 進 6 桁の大文字にする。 */
    public static String color(Object value) {
        Matcher m = value == null ? null : COLOR.matcher(value.toString().trim());
        if (m == null || !m.matches()) {
            throw new IllegalArgumentException("invalid color '" + value + "' (e.g. 1F4E79 or #1F4E79)");
        }
        return m.group(1).toUpperCase(Locale.ROOT);
    }

    /**
     * 用紙サイズ（{@code A4}, {@code Letter}, {@code 210mm x 297mm} など）を縦置きの幅・高さ（twip）にする。
     */
    public static int[] paper(Object value) {
        String s = value == null ? "" : value.toString().trim();
        int[] named = PAPERS.get(s.toLowerCase(Locale.ROOT));
        if (named != null) {
            return named.clone();
        }
        Matcher m = SIZE.matcher(s);
        if (m.matches()) {
            int a = twips(m.group(1));
            int b = twips(m.group(2));
            return new int[] {Math.min(a, b), Math.max(a, b)};
        }
        throw new IllegalArgumentException("invalid paper size '" + value
                + "' (A3, A4, A5, B4, B5, Letter, Legal, or e.g. 210mm x 297mm)");
    }

    private static int mm(double mm) {
        return (int) Math.round(mm * 1440 / 25.4);
    }
}
