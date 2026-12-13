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

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFStyle;
import org.apache.poi.xwpf.usermodel.XWPFStyles;
import org.apache.xmlbeans.XmlException;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyles;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.StylesDocument;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * md2doc4j が使うスタイル（内蔵スタイルの styleId で指定する）を、文書のスタイルに対応付ける。
 *
 * <p>解決の順序:</p>
 * <ol>
 *   <li>明示的な対応付け（設定ファイルの {@code styles}。styleId または表示名）</li>
 *   <li>文書に同じ styleId・種類のスタイルがあればそれ</li>
 *   <li>文書に同じ組み込み名（{@code w:name}、例: {@code heading 1}）のスタイルがあればそれ。
 *       日本語版 Word の文書は styleId が {@code 1} などになるが、組み込み名は英語のまま</li>
 *   <li>なければ内蔵スタイルの定義を文書に追加する（basedOn などの参照先も同じ方法で解決する）</li>
 * </ol>
 */
public final class StyleResolver {

    /** 本文 */
    public static final String NORMAL = "Normal";
    /** 箇条書き・番号付きリストの段落 */
    public static final String LIST_PARAGRAPH = "ListParagraph";
    /** 引用 */
    public static final String QUOTE = "Quote";
    /** コードブロック（段落スタイル） */
    public static final String SOURCE_CODE = "SourceCode";
    /** インラインコード（文字スタイル） */
    public static final String VERBATIM_CHAR = "VerbatimChar";
    /** リンク（文字スタイル） */
    public static final String HYPERLINK = "Hyperlink";
    /** 画像・図だけの段落 */
    public static final String FIGURE = "Figure";
    /** 水平線 */
    public static final String HORIZONTAL_RULE = "HorizontalRule";
    /** 表のセル内の段落 */
    public static final String TABLE_TEXT = "TableText";
    /** 表 */
    public static final String TABLE_GRID = "TableGrid";
    /** 脚注の本文 */
    public static final String FOOTNOTE_TEXT = "FootnoteText";
    /** 脚注番号（文字スタイル） */
    public static final String FOOTNOTE_REFERENCE = "FootnoteReference";
    /** キーボード入力（{@code <kbd>}、文字スタイル） */
    public static final String KEYBOARD_CHAR = "KeyboardChar";
    /** 表題（Front Matter の title） */
    public static final String TITLE = "Title";
    /** 目次の見出し */
    public static final String TOC_HEADING = "TOCHeading";
    /** 副題（表紙） */
    public static final String SUBTITLE = "Subtitle";
    /** 表紙の文字（作成者・日付など） */
    public static final String COVER_TEXT = "CoverText";
    /** ヘッダー */
    public static final String HEADER = "Header";
    /** 表の表題（HTML の {@code caption}） */
    public static final String CAPTION = "Caption";
    /** フッター */
    public static final String FOOTER = "Footer";

    /** 設定ファイルで使える別名（小文字）→ 内蔵 styleId */
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("heading1", "Heading1"), Map.entry("heading2", "Heading2"), Map.entry("heading3", "Heading3"),
            Map.entry("heading4", "Heading4"), Map.entry("heading5", "Heading5"), Map.entry("heading6", "Heading6"),
            Map.entry("paragraph", NORMAL), Map.entry("normal", NORMAL),
            Map.entry("list", LIST_PARAGRAPH), Map.entry("listparagraph", LIST_PARAGRAPH),
            Map.entry("quote", QUOTE), Map.entry("blockquote", QUOTE),
            Map.entry("code", SOURCE_CODE), Map.entry("codeblock", SOURCE_CODE), Map.entry("sourcecode", SOURCE_CODE),
            Map.entry("codechar", VERBATIM_CHAR), Map.entry("inlinecode", VERBATIM_CHAR),
            Map.entry("verbatimchar", VERBATIM_CHAR),
            Map.entry("link", HYPERLINK), Map.entry("hyperlink", HYPERLINK),
            Map.entry("figure", FIGURE), Map.entry("image", FIGURE),
            Map.entry("hr", HORIZONTAL_RULE), Map.entry("horizontalrule", HORIZONTAL_RULE),
            Map.entry("table", TABLE_GRID), Map.entry("tablegrid", TABLE_GRID),
            Map.entry("tabletext", TABLE_TEXT), Map.entry("tablecell", TABLE_TEXT),
            Map.entry("footnotetext", FOOTNOTE_TEXT), Map.entry("footnote", FOOTNOTE_TEXT),
            Map.entry("footnotereference", FOOTNOTE_REFERENCE),
            Map.entry("kbd", KEYBOARD_CHAR), Map.entry("keyboardchar", KEYBOARD_CHAR),
            Map.entry("alertnote", "AlertNote"), Map.entry("alerttip", "AlertTip"),
            Map.entry("alertimportant", "AlertImportant"), Map.entry("alertwarning", "AlertWarning"),
            Map.entry("alertcaution", "AlertCaution"),
            Map.entry("title", TITLE), Map.entry("subtitle", "Subtitle"), Map.entry("cover", "CoverText"),
            Map.entry("covertext", "CoverText"), Map.entry("header", "Header"), Map.entry("footer", "Footer"),
            Map.entry("toc", "TOC1"), Map.entry("tocheading", "TOCHeading"), Map.entry("caption", "Caption"));

    private static final String DEFAULT_STYLES = "default-styles.xml";
    private static final CTStyles DEFAULTS = loadDefaults();

    private final XWPFDocument document;
    private final Map<String, String> overrides;
    private final Map<String, String> resolved = new HashMap<>();

    /**
     * @param overrides 内蔵 styleId → 文書の styleId または表示名
     */
    public StyleResolver(XWPFDocument document, Map<String, String> overrides) {
        this.document = document;
        this.overrides = overrides;
    }

    public static String heading(int level) {
        return "Heading" + Math.max(1, Math.min(6, level));
    }

    /** 目次の項目（レベル 1〜6）。 */
    public static String toc(int level) {
        return "TOC" + Math.max(1, Math.min(6, level));
    }

    /** Alerts の種類（NOTE など）に対応する内蔵 styleId。 */
    public static String alert(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        return "Alert" + Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /**
     * 設定ファイルのキー（別名 {@code heading1}, {@code code} など、または内蔵 styleId）を内蔵 styleId にする。
     *
     * @return 対応する内蔵スタイルがなければ {@code null}
     */
    public static String builtInId(String key) {
        String alias = ALIASES.get(key.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", ""));
        if (alias != null) {
            return alias;
        }
        for (CTStyle style : DEFAULTS.getStyleList()) {
            if (style.getStyleId().equalsIgnoreCase(key)) {
                return style.getStyleId();
            }
        }
        return null;
    }

    /**
     * 内蔵スタイルの styleId に対応する、文書の styleId を返す。
     */
    public String resolve(String defaultId) {
        String id = resolved.get(defaultId);
        if (id == null) {
            id = doResolve(defaultId);
            resolved.put(defaultId, id);
        }
        return id;
    }

    private String doResolve(String defaultId) {
        CTStyle definition = defaultStyle(defaultId);
        XWPFStyles styles = styles();
        String override = overrides.get(defaultId);
        if (override != null) {
            String byOverride = find(styles, override, definition);
            if (byOverride != null) {
                return byOverride;
            }
        }
        String found = find(styles, defaultId, definition);
        if (found != null) {
            return found;
        }
        return importStyle(styles, definition);
    }

    /** styleId または組み込み名・表示名で、同じ種類のスタイルを探す。 */
    private static String find(XWPFStyles styles, String idOrName, CTStyle definition) {
        CTStyles ct = ctStyles(styles);
        if (ct == null) {
            return null;
        }
        List<CTStyle> list = ct.getStyleList();
        for (CTStyle style : list) {
            if (idOrName.equals(style.getStyleId()) && sameType(style, definition)) {
                return style.getStyleId();
            }
        }
        String wanted = definition.getName() != null && idOrName.equals(definition.getStyleId())
                ? definition.getName().getVal() : idOrName;
        String normalized = normalize(wanted);
        for (CTStyle style : list) {
            if (style.getName() != null && normalize(style.getName().getVal()).equals(normalized)
                    && sameType(style, definition)) {
                return style.getStyleId();
            }
        }
        return null;
    }

    private String importStyle(XWPFStyles styles, CTStyle definition) {
        CTStyle copy = (CTStyle) definition.copy();
        String id = definition.getStyleId();
        if (styles.styleExist(id)) {
            // 同じ styleId で種類の違うスタイルがある
            id = id + "Md2doc4j";
            copy.setStyleId(id);
        }
        // 既定のスタイルは文書側のものを使うため、追加するスタイルは既定にしない
        if (copy.isSetDefault()) {
            copy.unsetDefault();
        }
        // 自分自身を参照する解決（循環）を防ぐため、先に登録してから参照先を解決する
        resolved.put(definition.getStyleId(), id);
        if (copy.isSetBasedOn()) {
            copy.getBasedOn().setVal(resolve(copy.getBasedOn().getVal()));
        }
        if (copy.isSetNext()) {
            copy.getNext().setVal(resolve(copy.getNext().getVal()));
        }
        if (copy.isSetLink()) {
            copy.unsetLink();
        }
        styles.addStyle(new XWPFStyle(copy, styles));
        return id;
    }

    private XWPFStyles styles() {
        XWPFStyles styles = document.getStyles();
        return styles != null ? styles : document.createStyles();
    }

    private static CTStyles ctStyles(XWPFStyles styles) {
        return styles.getCtStyles();
    }

    private static boolean sameType(CTStyle a, CTStyle b) {
        return a.getType() == null || b.getType() == null || a.getType().equals(b.getType());
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
    }

    private static CTStyle defaultStyle(String id) {
        for (CTStyle style : DEFAULTS.getStyleList()) {
            if (id.equals(style.getStyleId())) {
                return style;
            }
        }
        throw new IllegalArgumentException("Unknown built-in style: " + id);
    }

    /** 内蔵スタイル一式（テンプレートを使わない場合の styles.xml）。 */
    static CTStyles defaults() {
        return (CTStyles) DEFAULTS.copy();
    }

    /** 内蔵スタイルの styleId と組み込み名（ドキュメント用）。 */
    static Map<String, String> builtInNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (CTStyle style : DEFAULTS.getStyleList()) {
            names.put(style.getStyleId(), style.getName() != null ? style.getName().getVal() : "");
        }
        return names;
    }

    private static CTStyles loadDefaults() {
        try (InputStream in = StyleResolver.class.getResourceAsStream(DEFAULT_STYLES)) {
            if (in == null) {
                throw new IllegalStateException(DEFAULT_STYLES + " not found");
            }
            return StylesDocument.Factory.parse(in).getStyles();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (XmlException e) {
            throw new IllegalStateException("Invalid " + DEFAULT_STYLES, e);
        }
    }
}
