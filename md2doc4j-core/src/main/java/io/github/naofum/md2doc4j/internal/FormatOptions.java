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

import java.util.Map;

/**
 * 用紙と文字の体裁（設定ファイルの {@code page} / {@code fonts}）。値が {@code null} の項目は文書（テンプレート）のまま。
 *
 * @param paper     用紙の縦置きの幅・高さ（twip）
 * @param landscape 横置きにするか
 * @param margins   余白（{@code top}, {@code bottom}, {@code left}, {@code right}, {@code header}, {@code footer}
 *                  → twip）
 * @param fonts     対象（{@code body}, {@code heading}, または内蔵 styleId）→ 文字の設定。この順に適用する
 */
public record FormatOptions(int[] paper, Boolean landscape, Map<String, Integer> margins, Map<String, FontSpec> fonts) {

    /** 本文（既定の文字と Normal スタイル）。 */
    public static final String BODY = "body";
    /** 表題と見出し 1〜6。 */
    public static final String HEADING = "heading";

    public static FormatOptions none() {
        return new FormatOptions(null, null, Map.of(), Map.of());
    }

    /**
     * 文字の設定。{@code null} の項目は変えない。
     *
     * @param size 大きさ（ポイント）
     * @param color 16 進 6 桁
     */
    public record FontSpec(String latin, String eastAsia, Double size, String color, Boolean bold) {
    }
}
