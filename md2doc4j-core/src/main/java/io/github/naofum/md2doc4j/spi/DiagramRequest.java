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

import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 図の描画要求。
 *
 * @param language コードブロックの言語名（例: {@code mermaid}）
 * @param source   図のソース
 * @param timeout  描画のタイムアウト
 * @param options  描画の設定（{@link #THEME}, {@link #FONT_FAMILY}, {@link #FONT_SIZE} など）。
 *                 描画エンジンが解釈できないキーは無視される
 */
public record DiagramRequest(String language, String source, Duration timeout, Map<String, String> options) {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);
    /** 図のテーマ（Mermaid: {@code default}, {@code neutral}, {@code forest}, {@code dark}, {@code base}） */
    public static final String THEME = "theme";
    /** 図の文字の CSS font-family */
    public static final String FONT_FAMILY = "fontFamily";
    /** 図の文字の大きさ（ピクセル） */
    public static final String FONT_SIZE = "fontSize";
    /**
     * PlantUML 用の設定の接頭辞（{@code plantuml.theme}, {@code plantuml.fontFamily}, {@code plantuml.fontSize},
     * {@code plantuml.layout}）。Mermaid の設定とはテーマ名やフォントの書き方が違うため分ける。
     */
    public static final String PLANTUML_PREFIX = "plantuml.";

    public DiagramRequest {
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(source, "source");
        if (timeout == null) {
            timeout = DEFAULT_TIMEOUT;
        }
        // キャッシュのキーに使うため、キーの順序を固定する
        options = options == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(options));
    }

    public DiagramRequest(String language, String source, Duration timeout) {
        this(language, source, timeout, Map.of());
    }

    public DiagramRequest(String language, String source) {
        this(language, source, DEFAULT_TIMEOUT, Map.of());
    }

    /** 設定の値。なければ {@code defaultValue}。 */
    public String option(String key, String defaultValue) {
        String value = options.get(key);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
