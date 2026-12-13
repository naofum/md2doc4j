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
package io.github.naofum.md2doc4j;

import io.github.naofum.md2doc4j.internal.FormatOptions;
import io.github.naofum.md2doc4j.internal.Lengths;
import io.github.naofum.md2doc4j.internal.RenderOptions;
import io.github.naofum.md2doc4j.internal.StyleResolver;
import io.github.naofum.md2doc4j.internal.TextTemplate;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 変換の設定。YAML ファイルから読み込むか、{@link #builder()} で作る。
 *
 * <pre>{@code
 * styles:                 # Markdown の要素 → 文書の Word スタイル（styleId または表示名）
 *   heading1: 見出し 1
 *   code: Source Code
 * alerts:
 *   labels:               # > [!NOTE] などの見出しに表示する文字
 *     note: 注記
 *     warning: 警告
 * links:
 *   markdownToDocx: true  # 他の .md へのリンクを .docx へのリンクにする
 * diagram:
 *   theme: neutral        # Mermaid のテーマ（default / neutral / forest / dark / base）
 *   fontFamily: "Meiryo, sans-serif"
 *   fontSize: 14
 *   svg: true             # PNG に加えて SVG も埋め込む（Word 2016 以降でベクター表示）
 *   plantuml:             # PlantUML（md2doc4j-plantuml を追加した場合）
 *     theme: cerulean
 *     fontFamily: Meiryo
 *     fontSize: 14
 *     layout: smetana     # smetana（既定、Java 内）/ dot（Graphviz）
 * page:                   # 用紙・余白（テンプレートを指定した場合も、書いた項目だけ上書きする）
 *   size: A4              # A3 / A4 / A5 / B4 / B5（JIS）/ Letter / Legal / "210mm x 297mm"
 *   orientation: portrait # portrait / landscape
 *   margin: { top: 25mm, bottom: 25mm, left: 20mm, right: 20mm }   # または margin: 20mm
 *   breakBeforeHeading: 1 # 見出し 1 の前で改ページ（0 でしない）
 *   header: { left: "{title}", right: "{docNumber}" }  # 文字だけなら中央揃え
 *   footer: "{page} / {pages}"   # {page} {pages} {today}、その他は Front Matter の値
 *   differentFirstPage: true     # 1 ページ目にヘッダー・フッターを出さない
 * headings:
 *   numbering: 3          # 見出し 1〜3 に番号
 *   format: ["第%1章", "%1.%2", "%1.%2.%3"]
 * cover:                  # 表紙（cover: true でも可）
 *   subtitle: "{subtitle}"
 *   lines: ["{author}", "{date}"]
 * fonts:                  # body / heading（表題と見出し 1〜6）/ styles と同じキー
 *   body: { latin: Century, eastAsia: ＭＳ 明朝, size: 10.5pt }
 *   heading: { family: Meiryo, color: 1F4E79 }
 *   heading1: { size: 16pt, bold: true }
 *   code: Consolas        # 欧文・和文とも同じフォント
 * toc:                    # [TOC] / [[_TOC_]] / <!-- toc --> の位置に Word の目次を入れる
 *   title: 目次
 *   depth: 3
 *   atStart: false        # 位置の指定がない文書でも先頭に入れる
 *   updateOnOpen: true    # Word で開いたときにページ番号を更新する
 * frontMatter:
 *   properties: true      # title / author / keywords などを文書のプロパティにする
 *   title: false          # title を表題として先頭に出力する
 * }</pre>
 *
 * <p>{@code styles} のキーは {@code heading1}〜{@code heading6}, {@code paragraph}, {@code list}, {@code quote},
 * {@code code}, {@code codeChar}, {@code link}, {@code figure}, {@code hr}, {@code table}, {@code tableText},
 * {@code footnoteText}, {@code footnoteReference}, {@code kbd}, {@code alertNote} など
 * （docs/ARCHITECTURE.md のスタイル一覧の内蔵 styleId も使える）。</p>
 */
public final class Md2DocxConfig {

    /** Alerts の種類（小文字）と既定の表示（GitHub と同じ英語）。 */
    private static final Map<String, String> DEFAULT_ALERT_LABELS = Map.of(
            "note", "Note", "tip", "Tip", "important", "Important", "warning", "Warning", "caution", "Caution");
    private static final Set<String> TOP_LEVEL_KEYS = Set.of(
            "styles", "alerts", "links", "diagram", "page", "fonts", "toc", "frontMatter", "headings", "cover");
    private static final Set<String> DIAGRAM_KEYS = Set.of(
            DiagramRequest.THEME, DiagramRequest.FONT_FAMILY, DiagramRequest.FONT_SIZE, "svg", "plantuml");
    private static final Set<String> PLANTUML_KEYS = Set.of("theme", "fontFamily", "fontSize", "layout");
    private static final Set<String> PLANTUML_LAYOUTS = Set.of("smetana", "dot");
    private static final Set<String> THEMES = Set.of("default", "neutral", "forest", "dark", "base");
    private static final Set<String> PAGE_KEYS = Set.of("size", "orientation", "margin", "breakBeforeHeading",
            "header", "footer", "differentFirstPage");
    private static final Set<String> HEADER_FOOTER_KEYS = Set.of("left", "center", "right");
    private static final Set<String> HEADINGS_KEYS = Set.of("numbering", "format");
    private static final Set<String> COVER_KEYS = Set.of("subtitle", "lines");
    private static final List<String> DEFAULT_COVER_LINES = List.of("{author}", "{date}");
    private static final Set<String> MARGIN_KEYS = Set.of("top", "bottom", "left", "right", "header", "footer");
    private static final Set<String> FONT_KEYS = Set.of("latin", "eastAsia", "family", "size", "color", "bold");
    private static final Set<String> TOC_KEYS = Set.of("title", "depth", "atStart", "updateOnOpen");
    private static final Set<String> FRONT_MATTER_KEYS = Set.of("properties", "title");

    private final Map<String, String> styles;
    private final Map<String, String> alertLabels;
    private final boolean markdownLinksToDocx;
    private final Map<String, String> diagramOptions;
    private final boolean embedSvg;
    private final int[] paper;
    private final Boolean landscape;
    private final Map<String, Integer> margins;
    private final Map<String, Font> fonts;
    private final RenderOptions.TocOptions toc;
    private final int pageBreakBeforeHeading;
    private final boolean frontMatterProperties;
    private final boolean frontMatterTitle;
    private final List<String> headingNumbers;
    private final FormatOptions.HeaderFooter header;
    private final FormatOptions.HeaderFooter footer;
    private final Boolean differentFirstPage;
    private final boolean cover;
    private final String coverSubtitle;
    private final List<String> coverLines;
    private final List<String> warnings;

    private Md2DocxConfig(Builder builder) {
        this.styles = Collections.unmodifiableMap(new LinkedHashMap<>(builder.styles));
        Map<String, String> labels = new LinkedHashMap<>(DEFAULT_ALERT_LABELS);
        labels.putAll(builder.alertLabels);
        this.alertLabels = Collections.unmodifiableMap(labels);
        this.markdownLinksToDocx = builder.markdownLinksToDocx;
        this.diagramOptions = Collections.unmodifiableMap(new LinkedHashMap<>(builder.diagramOptions));
        this.embedSvg = builder.embedSvg;
        this.paper = builder.paper == null ? null : builder.paper.clone();
        this.landscape = builder.landscape;
        this.margins = Collections.unmodifiableMap(new LinkedHashMap<>(builder.margins));
        this.fonts = Collections.unmodifiableMap(new LinkedHashMap<>(builder.fonts));
        this.toc = new RenderOptions.TocOptions(builder.tocTitle, builder.tocDepth, builder.tocAtStart,
                builder.tocUpdateOnOpen);
        this.pageBreakBeforeHeading = builder.pageBreakBeforeHeading;
        this.frontMatterProperties = builder.frontMatterProperties;
        this.frontMatterTitle = builder.frontMatterTitle;
        this.headingNumbers = List.copyOf(builder.headingNumbers);
        this.header = builder.header;
        this.footer = builder.footer;
        this.differentFirstPage = builder.differentFirstPage;
        this.cover = builder.cover;
        this.coverSubtitle = builder.coverSubtitle;
        this.coverLines = List.copyOf(builder.coverLines);
        this.warnings = List.copyOf(builder.warnings);
    }

    /** 既定の設定。 */
    public static Md2DocxConfig defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * YAML ファイルから読み込む。
     *
     * @throws Md2DocxException ファイルが読めない、または構造が不正な場合
     */
    public static Md2DocxConfig load(Path file) throws Md2DocxException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Object root = new Load(LoadSettings.builder().setLabel(file.toString()).build()).loadFromReader(reader);
            return fromYaml(root, file.toString());
        } catch (IOException e) {
            throw new Md2DocxException("Failed to read config " + file + ": " + e.getMessage(), e);
        } catch (YamlEngineException e) {
            throw new Md2DocxException("Invalid YAML in " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * YAML 文字列から読み込む。
     */
    public static Md2DocxConfig parse(String yaml) throws Md2DocxException {
        try {
            return fromYaml(new Load(LoadSettings.builder().build()).loadFromString(yaml), "config");
        } catch (YamlEngineException e) {
            throw new Md2DocxException("Invalid YAML: " + e.getMessage(), e);
        }
    }

    private static Md2DocxConfig fromYaml(Object root, String source) throws Md2DocxException {
        Builder builder = builder();
        if (root == null) {
            return builder.build();
        }
        Map<String, Object> top = map(root, source);
        for (String key : top.keySet()) {
            if (!TOP_LEVEL_KEYS.contains(key)) {
                builder.warnings.add(source + ": unknown key '" + key + "'");
            }
        }
        if (top.get("styles") != null) {
            for (Map.Entry<String, Object> e : map(top.get("styles"), source + ": styles").entrySet()) {
                builder.style(e.getKey(), string(e.getValue(), source + ": styles." + e.getKey()));
            }
        }
        if (top.get("alerts") != null) {
            Map<String, Object> alerts = map(top.get("alerts"), source + ": alerts");
            if (alerts.get("labels") != null) {
                for (Map.Entry<String, Object> e : map(alerts.get("labels"), source + ": alerts.labels").entrySet()) {
                    builder.alertLabel(e.getKey(), string(e.getValue(), source + ": alerts.labels." + e.getKey()));
                }
            }
        }
        if (top.get("links") != null) {
            Map<String, Object> links = map(top.get("links"), source + ": links");
            Object value = links.get("markdownToDocx");
            if (value != null) {
                if (!(value instanceof Boolean b)) {
                    throw new Md2DocxException(source + ": links.markdownToDocx must be true or false");
                }
                builder.markdownLinksToDocx(b);
            }
        }
        if (top.get("diagram") != null) {
            Map<String, Object> diagram = map(top.get("diagram"), source + ": diagram");
            for (Map.Entry<String, Object> e : diagram.entrySet()) {
                String key = e.getKey();
                Object value = e.getValue();
                String where = source + ": diagram." + key;
                if (!DIAGRAM_KEYS.contains(key)) {
                    builder.warnings.add(source + ": unknown key 'diagram." + key + "'");
                } else if (key.equals("plantuml")) {
                    parsePlantUml(map(value, where), builder, where);
                } else if (key.equals("svg")) {
                    if (!(value instanceof Boolean b)) {
                        throw new Md2DocxException(where + " must be true or false");
                    }
                    builder.embedSvg(b);
                } else if (key.equals(DiagramRequest.FONT_SIZE)) {
                    if (!(value instanceof Number n) || n.doubleValue() <= 0) {
                        throw new Md2DocxException(where + " must be a positive number (pixels)");
                    }
                    builder.diagramOption(key, String.valueOf(n.intValue()));
                } else {
                    builder.diagramOption(key, string(value, where));
                }
            }
        }
        if (top.get("page") != null) {
            parsePage(map(top.get("page"), source + ": page"), builder, source + ": page");
        }
        if (top.get("fonts") != null) {
            for (Map.Entry<String, Object> e : map(top.get("fonts"), source + ": fonts").entrySet()) {
                String where = source + ": fonts." + e.getKey();
                builder.font(e.getKey(), parseFont(e.getValue(), builder, where), where);
            }
        }
        if (top.get("toc") != null) {
            Map<String, Object> toc = map(top.get("toc"), source + ": toc");
            unknownKeys(toc, TOC_KEYS, builder, source + ": toc");
            if (toc.containsKey("title")) {
                builder.tocTitle = toc.get("title") == null ? "" : string(toc.get("title"), source + ": toc.title");
            }
            if (toc.get("depth") != null) {
                builder.tocDepth(integer(toc.get("depth"), 1, 6, source + ": toc.depth"));
            }
            if (toc.get("atStart") != null) {
                builder.tocAtStart(bool(toc.get("atStart"), source + ": toc.atStart"));
            }
            if (toc.get("updateOnOpen") != null) {
                builder.updateFieldsOnOpen(bool(toc.get("updateOnOpen"), source + ": toc.updateOnOpen"));
            }
        }
        if (top.get("frontMatter") != null) {
            Map<String, Object> fm = map(top.get("frontMatter"), source + ": frontMatter");
            unknownKeys(fm, FRONT_MATTER_KEYS, builder, source + ": frontMatter");
            if (fm.get("properties") != null) {
                builder.frontMatterProperties(bool(fm.get("properties"), source + ": frontMatter.properties"));
            }
            if (fm.get("title") != null) {
                builder.frontMatterTitle(bool(fm.get("title"), source + ": frontMatter.title"));
            }
        }
        if (top.get("headings") != null) {
            parseHeadings(map(top.get("headings"), source + ": headings"), builder, source + ": headings");
        }
        Object cover = top.get("cover");
        if (cover instanceof Boolean b) {
            builder.cover(b);
        } else if (cover != null) {
            Map<String, Object> c = map(cover, source + ": cover");
            unknownKeys(c, COVER_KEYS, builder, source + ": cover");
            String subtitle = c.containsKey("subtitle")
                    ? (c.get("subtitle") == null ? null : string(c.get("subtitle"), source + ": cover.subtitle"))
                    : builder.coverSubtitle;
            List<String> lines = c.containsKey("lines") ? strings(c.get("lines"), source + ": cover.lines")
                    : builder.coverLines;
            builder.cover(subtitle, lines);
        }
        return builder.build();
    }

    private static void parseHeadings(Map<String, Object> headings, Builder builder, String where)
            throws Md2DocxException {
        unknownKeys(headings, HEADINGS_KEYS, builder, where);
        Object numbering = headings.get("numbering");
        int depth = 0;
        if (numbering instanceof Boolean b) {
            depth = b ? 3 : 0;
        } else if (numbering != null) {
            depth = integer(numbering, 0, 6, where + ".numbering");
        }
        List<String> formats = headings.get("format") == null ? List.of()
                : strings(headings.get("format"), where + ".format");
        if (depth == 0 && !formats.isEmpty() && numbering == null) {
            depth = Math.min(6, formats.size());
        }
        builder.headingNumbering(depth, formats);
    }

    /** ヘッダー・フッター: 文字（中央）または {@code {left, center, right}}。 */
    private static String[] parseHeaderFooter(Object value, Builder builder, String where) throws Md2DocxException {
        if (value instanceof Map<?, ?>) {
            Map<String, Object> m = map(value, where);
            unknownKeys(m, HEADER_FOOTER_KEYS, builder, where);
            String[] parts = new String[3];
            int i = 0;
            for (String key : List.of("left", "center", "right")) {
                parts[i++] = m.get(key) == null ? null : string(m.get(key), where + "." + key);
            }
            return parts;
        }
        return new String[] {null, string(value, where), null};
    }

    private static List<String> strings(Object value, String where) throws Md2DocxException {
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                result.add(string(item, where));
            }
            return result;
        }
        return List.of(string(value, where));
    }

    /** {@code diagram.plantuml}: PlantUML のテーマ・フォント・レイアウト（{@code smetana} / {@code dot}）。 */
    private static void parsePlantUml(Map<String, Object> plantuml, Builder builder, String where)
            throws Md2DocxException {
        unknownKeys(plantuml, PLANTUML_KEYS, builder, where);
        for (Map.Entry<String, Object> e : plantuml.entrySet()) {
            String key = e.getKey();
            Object value = e.getValue();
            if (!PLANTUML_KEYS.contains(key) || value == null) {
                continue;
            }
            if (key.equals("fontSize")) {
                if (!(value instanceof Number n) || n.doubleValue() <= 0) {
                    throw new Md2DocxException(where + ".fontSize must be a positive number");
                }
                builder.diagramOption(DiagramRequest.PLANTUML_PREFIX + key, String.valueOf(n.intValue()));
            } else {
                String text = string(value, where + "." + key);
                if (key.equals("layout") && !PLANTUML_LAYOUTS.contains(text)) {
                    throw new Md2DocxException(where + ".layout must be smetana or dot");
                }
                builder.diagramOption(DiagramRequest.PLANTUML_PREFIX + key, text);
            }
        }
    }

    private static void parsePage(Map<String, Object> page, Builder builder, String where) throws Md2DocxException {
        unknownKeys(page, PAGE_KEYS, builder, where);
        try {
            if (page.get("size") != null) {
                builder.pageSize(string(page.get("size"), where + ".size"));
            }
            if (page.get("orientation") != null) {
                builder.orientation(string(page.get("orientation"), where + ".orientation"));
            }
            Object margin = page.get("margin");
            if (margin instanceof Map<?, ?>) {
                Map<String, Object> sides = map(margin, where + ".margin");
                unknownKeys(sides, MARGIN_KEYS, builder, where + ".margin");
                for (Map.Entry<String, Object> e : sides.entrySet()) {
                    if (MARGIN_KEYS.contains(e.getKey()) && e.getValue() != null) {
                        builder.margins.put(e.getKey(), Lengths.twips(e.getValue()));
                    }
                }
            } else if (margin != null) {
                builder.margin("all", margin.toString());
            }
        } catch (IllegalArgumentException e) {
            throw new Md2DocxException(where + ": " + e.getMessage(), e);
        }
        if (page.get("breakBeforeHeading") != null) {
            Object value = page.get("breakBeforeHeading");
            builder.pageBreakBeforeHeading(Boolean.FALSE.equals(value) ? 0
                    : integer(value, 0, 6, where + ".breakBeforeHeading"));
        }
        if (page.get("header") != null) {
            String[] h = parseHeaderFooter(page.get("header"), builder, where + ".header");
            builder.header(h[0], h[1], h[2]);
        }
        if (page.get("footer") != null) {
            String[] f = parseHeaderFooter(page.get("footer"), builder, where + ".footer");
            builder.footer(f[0], f[1], f[2]);
        }
        if (page.get("differentFirstPage") != null) {
            builder.differentFirstPage(bool(page.get("differentFirstPage"), where + ".differentFirstPage"));
        }
    }

    /** {@code "Meiryo"}（欧文・和文とも）または {@code {latin, eastAsia, family, size, color, bold}}。 */
    private static Font parseFont(Object value, Builder builder, String where) throws Md2DocxException {
        if (value instanceof String family) {
            return Font.of(family);
        }
        Map<String, Object> font = map(value, where);
        unknownKeys(font, FONT_KEYS, builder, where);
        String family = font.get("family") == null ? null : string(font.get("family"), where + ".family");
        String latin = font.get("latin") == null ? family : string(font.get("latin"), where + ".latin");
        String eastAsia = font.get("eastAsia") == null ? family : string(font.get("eastAsia"), where + ".eastAsia");
        try {
            Double size = font.get("size") == null ? null : Lengths.points(font.get("size"));
            String color = font.get("color") == null ? null : Lengths.color(font.get("color"));
            Boolean bold = font.get("bold") == null ? null : bool(font.get("bold"), where + ".bold");
            return new Font(latin, eastAsia, size, color, bold);
        } catch (IllegalArgumentException e) {
            throw new Md2DocxException(where + ": " + e.getMessage(), e);
        }
    }

    private static void unknownKeys(Map<String, Object> map, Set<String> known, Builder builder, String where) {
        for (String key : map.keySet()) {
            if (!known.contains(key)) {
                builder.warnings.add(where + ": unknown key '" + key + "'");
            }
        }
    }

    private static boolean bool(Object value, String where) throws Md2DocxException {
        if (!(value instanceof Boolean b)) {
            throw new Md2DocxException(where + " must be true or false");
        }
        return b;
    }

    private static int integer(Object value, int min, int max, String where) throws Md2DocxException {
        if (!(value instanceof Integer || value instanceof Long) || ((Number) value).longValue() < min
                || ((Number) value).longValue() > max) {
            throw new Md2DocxException(where + " must be an integer from " + min + " to " + max);
        }
        return ((Number) value).intValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value, String where) throws Md2DocxException {
        if (!(value instanceof Map<?, ?> m)) {
            throw new Md2DocxException(where + " must be a mapping");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            result.put(String.valueOf(e.getKey()), e.getValue());
        }
        return result;
    }

    private static String string(Object value, String where) throws Md2DocxException {
        if (value == null || value instanceof Map || value instanceof List) {
            throw new Md2DocxException(where + " must be a string");
        }
        return value.toString();
    }

    /** 設定のキー（別名）→ 文書の Word スタイル。 */
    public Map<String, String> styles() {
        return styles;
    }

    /** 内蔵 styleId → 文書の Word スタイル（StyleResolver 用）。 */
    Map<String, String> styleOverrides() {
        Map<String, String> result = new LinkedHashMap<>();
        styles.forEach((key, value) -> {
            String id = StyleResolver.builtInId(key);
            if (id != null) {
                result.put(id, value);
            }
        });
        return result;
    }

    /**
     * Alerts の見出しの表示（種類は {@code note}, {@code tip}, {@code important}, {@code warning}, {@code caution}）。
     */
    public String alertLabel(String type) {
        String key = type.toLowerCase(Locale.ROOT);
        return alertLabels.getOrDefault(key, type);
    }

    public boolean markdownLinksToDocx() {
        return markdownLinksToDocx;
    }

    /** 図の描画の設定（{@link DiagramRequest#options()} に渡す）。 */
    public Map<String, String> diagramOptions() {
        return diagramOptions;
    }

    /** 図に SVG も埋め込むか（既定 {@code true}）。 */
    public boolean embedSvg() {
        return embedSvg;
    }

    /** 用紙・余白・文字の設定（{@code page} / {@code fonts}）。 */
    FormatOptions formatOptions() {
        Map<String, FormatOptions.FontSpec> specs = new LinkedHashMap<>();
        fonts.forEach((target, f) -> specs.put(target,
                new FormatOptions.FontSpec(f.latin(), f.eastAsia(), f.size(), f.color(), f.bold())));
        Boolean firstPage = differentFirstPage != null ? differentFirstPage : cover ? Boolean.TRUE : null;
        return new FormatOptions(paper == null ? null : paper.clone(), landscape, margins, specs, header, footer,
                firstPage, headingNumbers);
    }

    /** 見出しの番号の書式（レベル 1 から順。空なら番号を付けない）。 */
    public List<String> headingNumbers() {
        return headingNumbers;
    }

    /** 表紙を作るか（既定 {@code false}）。 */
    public boolean cover() {
        return cover;
    }

    /**
     * 表紙の内容。表題は Front Matter の {@code title}、副題・行は {@code {name}} を Front Matter の値で置き換える
     * （値のない行は出さない）。
     */
    RenderOptions.Cover coverOptions(Map<String, String> values, List<String> warnings) {
        if (!cover) {
            return null;
        }
        String title = values.get("title");
        if (title == null || title.isBlank()) {
            warnings.add("Cover: no title in the front matter");
            title = null;
        }
        String subtitle = coverSubtitle == null ? null : TextTemplate.expandText(coverSubtitle, values);
        List<String> lines = new ArrayList<>();
        for (String line : coverLines) {
            String text = TextTemplate.expandText(line, values);
            if (text != null) {
                lines.add(text);
            }
        }
        return new RenderOptions.Cover(title, subtitle, lines);
    }

    /** 目次の設定。 */
    RenderOptions.TocOptions tocOptions() {
        return toc;
    }

    /** このレベル以下の見出しの前で改ページする（0 ならしない）。 */
    public int pageBreakBeforeHeading() {
        return pageBreakBeforeHeading;
    }

    /** Front Matter の内容を文書のプロパティ（タイトル・作成者など）にするか（既定 {@code true}）。 */
    public boolean frontMatterProperties() {
        return frontMatterProperties;
    }

    /** Front Matter の {@code title} を文書の先頭に表題として出力するか（既定 {@code false}）。 */
    public boolean frontMatterTitle() {
        return frontMatterTitle;
    }

    /** 文字の設定の対象（{@code body}, {@code heading}, または内蔵 styleId）→ 文字の設定。 */
    public Map<String, Font> fonts() {
        return fonts;
    }

    /** 他の .md へのリンクの変換だけを変えた設定。 */
    public Md2DocxConfig withMarkdownLinksToDocx(boolean value) {
        return toBuilder().markdownLinksToDocx(value).build();
    }

    /** この設定を元にした Builder（読み込み時の警告も引き継ぐ）。 */
    public Builder toBuilder() {
        Builder builder = builder();
        builder.styles.putAll(styles);
        builder.alertLabels.putAll(alertLabels);
        builder.markdownLinksToDocx = markdownLinksToDocx;
        builder.diagramOptions.putAll(diagramOptions);
        builder.embedSvg = embedSvg;
        builder.paper = paper == null ? null : paper.clone();
        builder.landscape = landscape;
        builder.margins.putAll(margins);
        builder.fonts.putAll(fonts);
        builder.tocTitle = toc.title();
        builder.tocDepth = toc.depth();
        builder.tocAtStart = toc.atStart();
        builder.tocUpdateOnOpen = toc.updateOnOpen();
        builder.pageBreakBeforeHeading = pageBreakBeforeHeading;
        builder.frontMatterProperties = frontMatterProperties;
        builder.frontMatterTitle = frontMatterTitle;
        builder.headingNumbers.addAll(headingNumbers);
        builder.header = header;
        builder.footer = footer;
        builder.differentFirstPage = differentFirstPage;
        builder.cover = cover;
        builder.coverSubtitle = coverSubtitle;
        builder.coverLines = new ArrayList<>(coverLines);
        builder.warnings.addAll(warnings);
        return builder;
    }

    /** 読み込み時に見つかった問題（未知のキーなど）。変換時の警告に含まれる。 */
    public List<String> warnings() {
        return warnings;
    }

    /**
     * 文字の設定。{@code null} の項目はテンプレート（内蔵スタイル）のまま。
     *
     * @param latin    欧文のフォント
     * @param eastAsia 和文のフォント
     * @param size     大きさ（ポイント）
     * @param color    色（16 進 6 桁、例 {@code 1F4E79}）
     * @param bold     太字
     */
    public record Font(String latin, String eastAsia, Double size, String color, Boolean bold) {

        public Font {
            if (size != null && !(size > 0)) {
                throw new IllegalArgumentException("font size must be positive: " + size);
            }
            if (color != null) {
                color = Lengths.color(color);
            }
        }

        /** 欧文・和文とも同じフォント。 */
        public static Font of(String family) {
            return new Font(family, family, null, null, null);
        }

        /** {@code null} の項目を {@code base} の値で補う。 */
        public Font withDefaults(Font base) {
            return new Font(latin != null ? latin : base.latin, eastAsia != null ? eastAsia : base.eastAsia,
                    size != null ? size : base.size, color != null ? color : base.color,
                    bold != null ? bold : base.bold);
        }
    }

    public static final class Builder {

        private final Map<String, String> styles = new LinkedHashMap<>();
        private final Map<String, String> alertLabels = new LinkedHashMap<>();
        private boolean markdownLinksToDocx;
        private final Map<String, String> diagramOptions = new LinkedHashMap<>();
        private boolean embedSvg = true;
        private int[] paper;
        private Boolean landscape;
        private final Map<String, Integer> margins = new LinkedHashMap<>();
        private final Map<String, Font> fonts = new LinkedHashMap<>();
        private String tocTitle = RenderOptions.TocOptions.defaults().title();
        private int tocDepth = RenderOptions.TocOptions.defaults().depth();
        private boolean tocAtStart;
        private boolean tocUpdateOnOpen = true;
        private int pageBreakBeforeHeading;
        private boolean frontMatterProperties = true;
        private boolean frontMatterTitle;
        private final List<String> headingNumbers = new ArrayList<>();
        private FormatOptions.HeaderFooter header;
        private FormatOptions.HeaderFooter footer;
        private Boolean differentFirstPage;
        private boolean cover;
        private String coverSubtitle = "{subtitle}";
        private List<String> coverLines = new ArrayList<>(DEFAULT_COVER_LINES);
        private final List<String> warnings = new ArrayList<>();

        private Builder() {
        }

        /**
         * 見出しに番号を付ける。
         *
         * @param depth   番号を付ける見出しのレベル（0 なら付けない）
         * @param formats レベル 1 から順の書式（{@code %1} がレベル 1 の番号。例: {@code "第%1章"}, {@code "%1.%2"}）。
         *                足りないレベルは {@code %1.} / {@code %1.%2} / {@code %1.%2.%3} … で補う
         */
        public Builder headingNumbering(int depth, List<String> formats) {
            if (depth < 0 || depth > 6) {
                throw new IllegalArgumentException("heading numbering depth must be 0 to 6: " + depth);
            }
            List<String> defaults = FormatOptions.defaultHeadingNumbers(depth);
            headingNumbers.clear();
            for (int i = 0; i < depth; i++) {
                headingNumbers.add(i < formats.size() ? formats.get(i) : defaults.get(i));
            }
            return this;
        }

        /**
         * ヘッダー。{@code {page}}（ページ番号）、{@code {pages}}（総ページ数）、{@code {today}}、
         * Front Matter のキー（{@code {title}} など）を使える。{@code null} の位置は空。中央だけなら中央揃え。
         */
        public Builder header(String left, String center, String right) {
            this.header = new FormatOptions.HeaderFooter(left, center, right);
            return this;
        }

        /** フッター（{@link #header} と同じ書き方）。 */
        public Builder footer(String left, String center, String right) {
            this.footer = new FormatOptions.HeaderFooter(left, center, right);
            return this;
        }

        /** 1 ページ目にヘッダー・フッターを出さない（表紙を作る場合の既定は {@code true}）。 */
        public Builder differentFirstPage(boolean value) {
            this.differentFirstPage = value;
            return this;
        }

        /** 表紙を作る（Front Matter の title、副題 {@code {subtitle}}、行 {@code {author}}, {@code {date}}）。 */
        public Builder cover(boolean value) {
            this.cover = value;
            return this;
        }

        /**
         * 表紙を作る。
         *
         * @param subtitle 副題（{@code null} なら出さない）
         * @param lines    表題・副題の下に並べる行（作成者・日付など）
         */
        public Builder cover(String subtitle, List<String> lines) {
            this.cover = true;
            this.coverSubtitle = subtitle;
            this.coverLines = new ArrayList<>(lines);
            return this;
        }

        /**
         * 用紙サイズ（{@code A3}, {@code A4}, {@code A5}, {@code B4}, {@code B5}（JIS）, {@code Letter}, {@code Legal}、
         * または {@code 210mm x 297mm}）。テンプレートを指定した場合も上書きする。
         *
         * @throws IllegalArgumentException 解釈できない場合
         */
        public Builder pageSize(String size) {
            this.paper = Lengths.paper(size);
            return this;
        }

        /** 用紙の向き（{@code portrait} / {@code landscape}）。 */
        public Builder orientation(String orientation) {
            switch (orientation.trim().toLowerCase(Locale.ROOT)) {
                case "portrait" -> landscape = false;
                case "landscape" -> landscape = true;
                default -> throw new IllegalArgumentException(
                        "invalid orientation '" + orientation + "' (portrait or landscape)");
            }
            return this;
        }

        /**
         * 余白。
         *
         * @param side   {@code top}, {@code bottom}, {@code left}, {@code right}, {@code header}（ヘッダーの位置）,
         *               {@code footer}（フッターの位置）, {@code all}（上下左右）
         * @param length 長さ（{@code 20mm}, {@code 2cm}, {@code 1in}, {@code 72pt}。数値だけなら mm）
         */
        public Builder margin(String side, String length) {
            int twips = Lengths.twips(length);
            if (side.equals("all")) {
                for (String s : List.of("top", "bottom", "left", "right")) {
                    margins.put(s, twips);
                }
            } else if (MARGIN_KEYS.contains(side)) {
                margins.put(side, twips);
            } else {
                throw new IllegalArgumentException("unknown margin '" + side + "'");
            }
            return this;
        }

        /**
         * 文字の設定。テンプレートを指定した場合も、対応するスタイルを上書きする。
         *
         * @param target {@code body}（本文の既定）, {@code heading}（表題と見出し 1〜6）, または {@code styles} と同じキー
         *               （{@code heading1}, {@code code}, {@code codeChar}, {@code quote}, {@code tableText} など）
         */
        public Builder font(String target, Font font) {
            return font(target, font, "fonts." + target);
        }

        private Builder font(String target, Font font, String where) {
            Objects.requireNonNull(font, "font");
            String key;
            if (target.equalsIgnoreCase(FormatOptions.BODY)) {
                key = FormatOptions.BODY;
            } else if (target.equalsIgnoreCase(FormatOptions.HEADING) || target.equalsIgnoreCase("headings")) {
                key = FormatOptions.HEADING;
            } else {
                key = StyleResolver.builtInId(target);
                if (key == null) {
                    warnings.add(where + ": unknown style key '" + target + "'");
                    return this;
                }
            }
            fonts.merge(key, font, (previous, added) -> added.withDefaults(previous));
            return this;
        }

        /**
         * 目次の見出しと、載せる見出しのレベル（1〜6）。目次は Markdown の {@code [TOC]}、{@code [[_TOC_]]}、
         * {@code <!-- toc -->} の位置に入る。
         *
         * @param title 目次の見出し（空文字なら見出しを出さない）
         */
        public Builder toc(String title, int depth) {
            this.tocTitle = Objects.requireNonNull(title, "title");
            return tocDepth(depth);
        }

        private Builder tocDepth(int depth) {
            if (depth < 1 || depth > 6) {
                throw new IllegalArgumentException("toc depth must be 1 to 6: " + depth);
            }
            this.tocDepth = depth;
            return this;
        }

        /** 目次の位置の指定がない文書でも、先頭に目次を入れる（既定 {@code false}）。 */
        public Builder tocAtStart(boolean value) {
            this.tocAtStart = value;
            return this;
        }

        /** 目次がある文書を Word で開いたときにフィールドを更新する（ページ番号を入れる。既定 {@code true}）。 */
        public Builder updateFieldsOnOpen(boolean value) {
            this.tocUpdateOnOpen = value;
            return this;
        }

        /** このレベル以下の見出し（例: 1 なら見出し 1）の前で改ページする。0 ならしない（既定）。 */
        public Builder pageBreakBeforeHeading(int level) {
            if (level < 0 || level > 6) {
                throw new IllegalArgumentException("heading level must be 0 to 6: " + level);
            }
            this.pageBreakBeforeHeading = level;
            return this;
        }

        /** Front Matter の内容を文書のプロパティ（タイトル・作成者・キーワードなど）にする（既定 {@code true}）。 */
        public Builder frontMatterProperties(boolean value) {
            this.frontMatterProperties = value;
            return this;
        }

        /** Front Matter の {@code title} を文書の先頭に表題（Title スタイル）として出力する（既定 {@code false}）。 */
        public Builder frontMatterTitle(boolean value) {
            this.frontMatterTitle = value;
            return this;
        }

        /**
         * @param element Markdown の要素（{@code heading1} などの別名、または内蔵 styleId）
         * @param style   文書の Word スタイルの styleId または表示名
         */
        public Builder style(String element, String style) {
            Objects.requireNonNull(element, "element");
            Objects.requireNonNull(style, "style");
            if (StyleResolver.builtInId(element) == null) {
                warnings.add("Unknown style key '" + element + "'");
            }
            styles.put(element, style);
            return this;
        }

        public Builder alertLabel(String type, String label) {
            String key = type.toLowerCase(Locale.ROOT);
            if (!DEFAULT_ALERT_LABELS.containsKey(key)) {
                warnings.add("Unknown alert type '" + type + "'");
            }
            alertLabels.put(key, Objects.requireNonNull(label, "label"));
            return this;
        }

        /** 他の .md / .markdown ファイルへの相対リンクを .docx へのリンクにする。 */
        public Builder markdownLinksToDocx(boolean value) {
            this.markdownLinksToDocx = value;
            return this;
        }

        /**
         * 図の描画の設定（{@link DiagramRequest#THEME}, {@link DiagramRequest#FONT_FAMILY},
         * {@link DiagramRequest#FONT_SIZE}）。
         */
        public Builder diagramOption(String key, String value) {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            if (DiagramRequest.THEME.equals(key) && !THEMES.contains(value)) {
                warnings.add("Unknown diagram theme '" + value + "' (available: default, neutral, forest, dark, base)");
            }
            diagramOptions.put(key, value);
            return this;
        }

        /** 図に PNG に加えて SVG も埋め込む（既定 {@code true}）。 */
        public Builder embedSvg(boolean value) {
            this.embedSvg = value;
            return this;
        }

        public Md2DocxConfig build() {
            return new Md2DocxConfig(this);
        }
    }
}
