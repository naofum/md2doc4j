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

import org.apache.poi.xwpf.usermodel.VerticalAlign;
import org.apache.poi.xwpf.usermodel.XWPFRun;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文字の書式の状態（Markdown の強調と、HTML のタグの入れ子を数える）。
 */
final class InlineFormat {

    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))");

    int bold;
    int italic;
    int strike;
    int underline;
    int superscript;
    int subscript;
    int keyboard;
    int code;
    int mark;

    InlineFormat copy() {
        InlineFormat c = new InlineFormat();
        c.bold = bold;
        c.italic = italic;
        c.strike = strike;
        c.underline = underline;
        c.superscript = superscript;
        c.subscript = subscript;
        c.keyboard = keyboard;
        c.code = code;
        c.mark = mark;
        return c;
    }

    /**
     * HTML の書式タグの開始・終了を反映する。
     *
     * @return 書式タグとして扱った場合 {@code true}
     */
    boolean applyTag(String name, boolean open) {
        int d = open ? 1 : -1;
        switch (name.toLowerCase(Locale.ROOT)) {
            case "b", "strong" -> bold = Math.max(0, bold + d);
            case "i", "em", "cite", "var", "dfn" -> italic = Math.max(0, italic + d);
            case "s", "del", "strike" -> strike = Math.max(0, strike + d);
            case "u", "ins" -> underline = Math.max(0, underline + d);
            case "sup" -> superscript = Math.max(0, superscript + d);
            case "sub" -> subscript = Math.max(0, subscript + d);
            case "kbd" -> keyboard = Math.max(0, keyboard + d);
            case "code", "tt", "samp" -> code = Math.max(0, code + d);
            case "mark" -> mark = Math.max(0, mark + d);
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * 書式を run に設定する。文字スタイル（コード・キーボード）は呼び出し側で設定する。
     */
    void applyTo(XWPFRun run) {
        if (bold > 0) {
            run.setBold(true);
        }
        if (italic > 0) {
            run.setItalic(true);
        }
        if (strike > 0) {
            run.setStrikeThrough(true);
        }
        if (underline > 0) {
            run.setUnderline(org.apache.poi.xwpf.usermodel.UnderlinePatterns.SINGLE);
        }
        if (superscript > 0) {
            run.setVerticalAlignment(VerticalAlign.SUPERSCRIPT.name().toLowerCase(Locale.ROOT));
        } else if (subscript > 0) {
            run.setVerticalAlignment(VerticalAlign.SUBSCRIPT.name().toLowerCase(Locale.ROOT));
        }
        if (mark > 0) {
            run.setTextHighlightColor("yellow");
        }
    }

    /** HTML タグの属性（名前は小文字）。 */
    static Map<String, String> attributes(String tag) {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        Matcher m = ATTRIBUTE.matcher(tag);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            result.put(m.group(1).toLowerCase(Locale.ROOT), org.jsoup.parser.Parser.unescapeEntities(value, true));
        }
        return result;
    }
}
