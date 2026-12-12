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

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * ヘッダー・フッター・表紙の文字の置き換え（{@code {title}}, {@code {page}} など）。
 *
 * <ul>
 *   <li>{@code {page}} / {@code {pages}}: ページ番号 / 総ページ数（Word のフィールド。ヘッダー・フッターのみ）</li>
 *   <li>{@code {today}}: 変換した日（yyyy-MM-dd）</li>
 *   <li>それ以外: Front Matter の同じ名前の値（リストは「, 」で連結）</li>
 * </ul>
 * <p>{@code {{} / {@code }}} で波かっこそのもの。</p>
 */
public final class TextTemplate {

    /** ページ番号のフィールド */
    public static final String PAGE = "page";
    /** 総ページ数のフィールド */
    public static final String PAGES = "pages";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{|}}|\\{([A-Za-z_][A-Za-z0-9_.-]*)}");

    private TextTemplate() {
    }

    /**
     * 置き換えた結果の断片。
     *
     * @param text  文字（{@code field} が {@code null} のとき）
     * @param field Word のフィールドの命令（{@code PAGE} など）
     */
    public record Segment(String text, String field) {
    }

    /** Front Matter から置き換えに使う値を作る。 */
    public static Map<String, String> values(Map<String, Object> frontMatter, String today) {
        Map<String, String> values = new LinkedHashMap<>();
        frontMatter.forEach((key, value) -> {
            if (value instanceof Collection<?> c) {
                values.put(key, c.stream().filter(v -> v != null && !(v instanceof Map))
                        .map(v -> String.valueOf(v).strip()).collect(Collectors.joining(", ")));
            } else if (value != null && !(value instanceof Map)) {
                values.put(key, String.valueOf(value).strip());
            }
        });
        values.putIfAbsent("today", today);
        return values;
    }

    /**
     * @param fields   {@code {page}} / {@code {pages}} をフィールドにするか（{@code false} なら値がないものとして扱う）
     * @param missing  値がなかった名前の格納先
     */
    public static List<Segment> expand(String template, Map<String, String> values, boolean fields,
                                       List<String> missing) {
        List<Segment> result = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        Matcher m = PLACEHOLDER.matcher(template);
        int last = 0;
        while (m.find()) {
            text.append(template, last, m.start());
            last = m.end();
            String name = m.group(1);
            if (name == null) {
                text.append(m.group().charAt(0));
            } else if (fields && (name.equals(PAGE) || name.equals(PAGES))) {
                if (!text.isEmpty()) {
                    result.add(new Segment(text.toString(), null));
                    text.setLength(0);
                }
                result.add(new Segment(null, name.equals(PAGE) ? "PAGE" : "NUMPAGES"));
            } else if (values.containsKey(name)) {
                text.append(values.get(name));
            } else {
                missing.add(name);
            }
        }
        text.append(template.substring(last));
        if (!text.isEmpty()) {
            result.add(new Segment(text.toString(), null));
        }
        return result;
    }

    /**
     * 文字だけに置き換える（表紙用）。置き換える名前があり、そのどれにも値がなければ {@code null}（その行を出さない）。
     */
    public static String expandText(String template, Map<String, String> values) {
        List<String> missing = new ArrayList<>();
        List<Segment> segments = expand(template, values, false, missing);
        Matcher m = PLACEHOLDER.matcher(template);
        int placeholders = 0;
        while (m.find()) {
            if (m.group(1) != null) {
                placeholders++;
            }
        }
        if (placeholders > 0 && missing.size() == placeholders) {
            return null;
        }
        String text = segments.stream().map(Segment::text).collect(Collectors.joining()).strip();
        return text.isEmpty() ? null : text;
    }
}
