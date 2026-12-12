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

import java.util.List;
import java.util.Map;

/**
 * 用紙と文字の体裁（設定ファイルの {@code page} / {@code fonts} / {@code headings}）。
 * 値が {@code null} の項目は文書（テンプレート）のまま。
 *
 * @param paper              用紙の縦置きの幅・高さ（twip）
 * @param landscape          横置きにするか
 * @param margins            余白（{@code top}, {@code bottom}, {@code left}, {@code right}, {@code header},
 *                           {@code footer} → twip）
 * @param fonts              対象（{@code body}, {@code heading}, または内蔵 styleId）→ 文字の設定。この順に適用する
 * @param header             ヘッダー
 * @param footer             フッター
 * @param differentFirstPage 1 ページ目にヘッダー・フッターを出さない
 * @param headingNumbers     見出しの番号の書式（レベル 1 から順。Word の lvlText と同じ {@code %1.%2}）。空なら番号を付けない
 */
public record FormatOptions(int[] paper, Boolean landscape, Map<String, Integer> margins, Map<String, FontSpec> fonts,
                            HeaderFooter header, HeaderFooter footer, Boolean differentFirstPage,
                            List<String> headingNumbers) {

    /** 本文（既定の文字と Normal スタイル）。 */
    public static final String BODY = "body";
    /** 表題と見出し 1〜6。 */
    public static final String HEADING = "heading";

    public static FormatOptions none() {
        return new FormatOptions(null, null, Map.of(), Map.of(), null, null, null, List.of());
    }

    /**
     * 文字の設定。{@code null} の項目は変えない。
     *
     * @param size 大きさ（ポイント）
     * @param color 16 進 6 桁
     */
    public record FontSpec(String latin, String eastAsia, Double size, String color, Boolean bold) {
    }

    /**
     * ヘッダー・フッターの内容（{@link TextTemplate} の置き換えを使える）。{@code null} の位置は空。
     * 中央だけを指定した場合は中央揃えの段落、それ以外はタブで左・中央・右に配置する。
     */
    public record HeaderFooter(String left, String center, String right) {

        boolean centerOnly() {
            return left == null && right == null;
        }
    }

    /** 見出しの番号の既定の書式（1. / 1.1 / 1.1.1 …）。 */
    public static List<String> defaultHeadingNumbers(int depth) {
        List<String> formats = new java.util.ArrayList<>();
        for (int level = 1; level <= depth; level++) {
            if (level == 1) {
                formats.add("%1.");
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i <= level; i++) {
                    sb.append(i > 1 ? "." : "").append('%').append(i);
                }
                formats.add(sb.toString());
            }
        }
        return formats;
    }
}
