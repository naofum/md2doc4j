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

import org.apache.poi.ooxml.POIXMLProperties;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 文書の先頭の YAML Front Matter（{@code ---} で囲んだ部分）。
 *
 * <p>YAML として読めて、内容が対応付け（キー: 値）の場合だけ Front Matter とみなす（それ以外は Markdown の水平線など）。</p>
 *
 * @param data     Front Matter の内容（なければ空）
 * @param markdown Front Matter を除いた Markdown
 */
public record FrontMatter(Map<String, Object> data, String markdown) {

    private static final Pattern BLOCK = Pattern.compile("\\A(?:\\uFEFF)?---[ \\t]*\\r?\\n(.*?)(?:\\r?\\n)?^(?:---|\\.\\.\\.)[ \\t]*(?:\\r?\\n|\\z)",
            Pattern.DOTALL | Pattern.MULTILINE);

    /** 文書のプロパティに対応付けるキー（小文字）。それ以外のキーはユーザー設定のプロパティにする。 */
    private static final Map<String, String> CORE_KEYS = Map.ofEntries(
            Map.entry("title", "title"), Map.entry("subtitle", "subject"), Map.entry("subject", "subject"),
            Map.entry("author", "creator"), Map.entry("authors", "creator"), Map.entry("creator", "creator"),
            Map.entry("description", "description"), Map.entry("abstract", "description"),
            Map.entry("summary", "description"),
            Map.entry("keywords", "keywords"), Map.entry("tags", "keywords"),
            Map.entry("category", "category"), Map.entry("categories", "category"),
            Map.entry("date", "created"), Map.entry("status", "contentStatus"), Map.entry("version", "version"));

    public static FrontMatter parse(String markdown, List<String> warnings) {
        Matcher m = BLOCK.matcher(markdown);
        if (!m.find()) {
            return new FrontMatter(Map.of(), markdown);
        }
        Object yaml;
        try {
            yaml = new Load(LoadSettings.builder().setLabel("front matter").build()).loadFromString(m.group(1));
        } catch (YamlEngineException e) {
            if (m.group(1).contains(":")) {
                warnings.add("Front matter is not valid YAML and is shown as text: " + firstLine(e.getMessage()));
            }
            return new FrontMatter(Map.of(), markdown);
        }
        if (!(yaml instanceof Map<?, ?> map)) {
            return new FrontMatter(Map.of(), markdown);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        map.forEach((k, v) -> data.put(String.valueOf(k), v));
        // 行番号がずれないよう、Front Matter の行は空行にする
        String blank = "\n".repeat((int) m.group().chars().filter(c -> c == '\n').count());
        return new FrontMatter(data, blank + markdown.substring(m.end()));
    }

    /** Front Matter の {@code title}（なければ {@code null}）。 */
    public String title() {
        Object title = data.get("title");
        return title == null ? null : text(title);
    }

    /**
     * 文書のプロパティ（タイトル・作成者・キーワードなど）を設定する。対応するものがないキーは、文字・数値・真偽値なら
     * ユーザー設定のプロパティにする（Word の DOCPROPERTY フィールドで参照できる）。
     */
    public void applyTo(XWPFDocument document, List<String> warnings) {
        if (data.isEmpty()) {
            return;
        }
        POIXMLProperties properties = document.getProperties();
        POIXMLProperties.CoreProperties core = properties.getCoreProperties();
        POIXMLProperties.CustomProperties custom = properties.getCustomProperties();
        for (Map.Entry<String, Object> e : data.entrySet()) {
            Object value = e.getValue();
            if (value == null || value instanceof Map) {
                continue;
            }
            String property = CORE_KEYS.get(e.getKey().toLowerCase(Locale.ROOT));
            if (property == null) {
                addCustom(custom, e.getKey(), value);
                continue;
            }
            String text = text(value);
            switch (property) {
                case "title" -> core.setTitle(text);
                case "subject" -> core.setSubjectProperty(text);
                case "creator" -> core.setCreator(value instanceof Collection<?> ? join(value, "; ") : text);
                case "description" -> core.setDescription(text);
                case "keywords" -> core.setKeywords(join(value, ", "));
                case "category" -> core.setCategory(join(value, ", "));
                case "contentStatus" -> core.setContentStatus(text);
                case "version" -> core.setVersion(text);
                case "created" -> {
                    Date date = date(text);
                    if (date != null) {
                        core.setCreated(Optional.of(date));
                    } else {
                        warnings.add("Front matter: cannot parse date '" + text + "' (use e.g. 2026-12-12)");
                    }
                }
                default -> throw new IllegalStateException(property);
            }
        }
    }

    private static void addCustom(POIXMLProperties.CustomProperties custom, String name, Object value) {
        if (custom.contains(name)) {
            return;
        }
        if (value instanceof Boolean b) {
            custom.addProperty(name, b);
        } else if (value instanceof Integer || value instanceof Long) {
            long n = ((Number) value).longValue();
            if (n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE) {
                custom.addProperty(name, (int) n);
            } else {
                custom.addProperty(name, String.valueOf(n));
            }
        } else if (value instanceof Number n) {
            custom.addProperty(name, n.doubleValue());
        } else {
            custom.addProperty(name, join(value, ", "));
        }
    }

    private static Date date(String text) {
        try {
            return Date.from(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeParseException e) {
            // 日付のみ
        }
        try {
            return Date.from(LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String text(Object value) {
        return value instanceof Collection<?> ? join(value, ", ") : String.valueOf(value).strip();
    }

    private static String join(Object value, String separator) {
        if (value instanceof Collection<?> c) {
            return c.stream().filter(v -> v != null && !(v instanceof Map))
                    .map(v -> String.valueOf(v).strip()).collect(Collectors.joining(separator));
        }
        return String.valueOf(value).strip();
    }

    private static String firstLine(String s) {
        int nl = s == null ? -1 : s.indexOf('\n');
        return nl < 0 ? String.valueOf(s) : s.substring(0, nl);
    }
}
