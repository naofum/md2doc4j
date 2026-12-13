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
package io.github.naofum.md2doc4j.plantuml;

import io.github.naofum.md2doc4j.spi.DiagramRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * コードブロックの PlantUML のソースを、描画するソースにする。
 *
 * <ul>
 *   <li>{@code @startuml} などの開始行がなければ {@code @startuml} 〜 {@code @enduml} で囲む</li>
 *   <li>開始行の直後に、設定（レイアウト・テーマ・フォント・PNG の倍率）の行を差し込む。図の中の指定が後にあれば、そちらが優先される</li>
 *   <li>レイアウトは既定で Smetana（Java 内の Graphviz 互換。外部の dot を使わない。D-042）</li>
 * </ul>
 *
 * @param text          描画するソース
 * @param userStartLine 元のソースの開始行の位置（0 から。囲んだ場合は -1）
 * @param inserted      差し込んだ行数（囲んだ場合の {@code @startuml} を含む）
 */
record PlantUmlSource(String text, int userStartLine, int inserted) {

    /** PNG の倍率（表示の大きさの 2 倍。Word で拡大しても粗くならないように） */
    static final int PNG_SCALE = 2;
    /** レイアウトの既定 */
    static final String DEFAULT_LAYOUT = "smetana";

    private static final Pattern START = Pattern.compile("(?i)^\\s*@start\\w*.*$");
    private static final Pattern LAYOUT = Pattern.compile("(?im)^\\s*!pragma\\s+layout\\b");
    private static final Pattern THEME = Pattern.compile("(?im)^\\s*!theme\\b");

    /**
     * @param png PNG 用か（倍率の指定を差し込む）
     */
    static PlantUmlSource prepare(DiagramRequest request, boolean png) {
        String source = request.source().replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = new ArrayList<>(List.of(source.split("\n", -1)));
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.isEmpty() || line.startsWith("'")) {
                continue;
            }
            if (START.matcher(line).matches()) {
                start = i;
            }
            break;
        }

        List<String> directives = directives(request.options(), source, png);
        List<String> out = new ArrayList<>();
        int inserted;
        if (start < 0) {
            out.add("@startuml");
            out.addAll(directives);
            out.addAll(lines);
            out.add("@enduml");
            inserted = directives.size() + 1;
        } else {
            out.addAll(lines.subList(0, start + 1));
            out.addAll(directives);
            out.addAll(lines.subList(start + 1, lines.size()));
            inserted = directives.size();
        }
        return new PlantUmlSource(String.join("\n", out) + "\n", start, inserted);
    }

    private static List<String> directives(Map<String, String> options, String source, boolean png) {
        List<String> directives = new ArrayList<>();
        String layout = option(options, "layout", DEFAULT_LAYOUT).toLowerCase(Locale.ROOT);
        if (layout.equals("smetana") && !LAYOUT.matcher(source).find()) {
            directives.add("!pragma layout smetana");
        }
        String theme = option(options, "theme", null);
        if (theme != null && !THEME.matcher(source).find()) {
            directives.add("!theme " + theme.strip());
        }
        String font = option(options, "fontFamily", null);
        if (font != null) {
            directives.add("skinparam defaultFontName " + font.strip());
        }
        String size = option(options, "fontSize", null);
        if (size != null && size.strip().matches("\\d+")) {
            directives.add("skinparam defaultFontSize " + size.strip());
        }
        if (png) {
            // skinparam dpi は JSON・YAML などで効かないため scale を使う（図の中の scale が後にあればそちらが優先）
            directives.add("scale " + PNG_SCALE);
        }
        return directives;
    }

    private static String option(Map<String, String> options, String key, String defaultValue) {
        String value = options.get(DiagramRequest.PLANTUML_PREFIX + key);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    /**
     * 描画したソースの行（0 から）を、元のソースの行（1 から）にする。差し込んだ行なら 0。
     */
    int userLine(int textLine) {
        if (userStartLine < 0) {
            int line = textLine - inserted;
            return line >= 0 ? line + 1 : 0;
        }
        if (textLine <= userStartLine) {
            return textLine + 1;
        }
        int line = textLine - inserted;
        return line > userStartLine ? line + 1 : 0;
    }
}
