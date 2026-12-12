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
package io.github.naofum.md2doc4j.mermaid.graaljs;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Selector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SVG の {@code <style>} の規則を各要素の {@code style} 属性に展開し、{@code <style>} を取り除く。
 *
 * <p>Word の SVG 表示は {@code <style>} の規則を一部しか適用しない（mindmap の線が塗りつぶされるなど）。
 * 規則を展開した SVG は、CSS の解釈に依存せずに表示できる。詳細度（ID・クラス・要素）と出現順、
 * {@code !important}、既存の {@code style} 属性の優先順位を CSS と同じに扱う。</p>
 */
final class CssInliner {

    private static final Pattern ID = Pattern.compile("#[\\w-]+");
    private static final Pattern CLASS_ATTR_PSEUDO = Pattern.compile("\\.[\\w-]+|\\[[^]]*]|:(?!:)[\\w-]+");
    private static final Pattern TYPE = Pattern.compile("(?:^|[\\s>+~])([a-zA-Z][\\w-]*)");

    private CssInliner() {
    }

    private record Declaration(String property, String value, boolean important, int[] specificity, int order) {
    }

    static String inline(String svg) {
        Document doc = Jsoup.parse(svg, "", Parser.xmlParser());
        doc.outputSettings().prettyPrint(false).syntax(Document.OutputSettings.Syntax.xml)
                .escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml);
        StringBuilder css = new StringBuilder();
        for (Element style : doc.select("style")) {
            css.append(style.wholeText()).append('\n');
            style.remove();
        }
        Map<Element, Map<String, Declaration>> computed = new HashMap<>();
        int order = 0;
        for (String rule : rules(css.toString())) {
            int open = rule.indexOf('{');
            String selectors = rule.substring(0, open).trim();
            String body = rule.substring(open + 1, rule.length() - 1);
            List<String[]> declarations = declarations(body);
            if (declarations.isEmpty()) {
                continue;
            }
            for (String selector : selectors.split(",")) {
                String s = selector.trim();
                if (s.isEmpty() || s.startsWith("@")) {
                    continue;
                }
                List<Element> matched;
                try {
                    matched = doc.select(s);
                } catch (Selector.SelectorParseException | IllegalArgumentException e) {
                    continue;
                }
                int[] specificity = specificity(s);
                for (String[] d : declarations) {
                    order++;
                    boolean important = d[1].toLowerCase(Locale.ROOT).endsWith("!important");
                    String value = important ? d[1].substring(0, d[1].length() - "!important".length()).trim() : d[1];
                    Declaration declaration = new Declaration(d[0], value, important, specificity, order);
                    for (Element e : matched) {
                        Map<String, Declaration> map = computed.computeIfAbsent(e, k -> new LinkedHashMap<>());
                        Declaration existing = map.get(d[0]);
                        if (existing == null || wins(declaration, existing)) {
                            map.put(d[0], declaration);
                        }
                    }
                }
            }
        }
        for (Map.Entry<Element, Map<String, Declaration>> entry : computed.entrySet()) {
            Element e = entry.getKey();
            Map<String, String> result = new LinkedHashMap<>();
            Map<String, Boolean> importance = new HashMap<>();
            entry.getValue().forEach((p, d) -> {
                result.put(p, d.value());
                importance.put(p, d.important());
            });
            // 既存の style 属性は、!important でない規則より優先される
            for (String[] d : declarations(e.attr("style"))) {
                boolean important = d[1].toLowerCase(Locale.ROOT).endsWith("!important");
                String value = important ? d[1].substring(0, d[1].length() - "!important".length()).trim() : d[1];
                if (important || !importance.getOrDefault(d[0], false)) {
                    result.put(d[0], value);
                }
            }
            StringBuilder style = new StringBuilder();
            result.forEach((p, v) -> style.append(p).append(':').append(v).append(';'));
            e.attr("style", style.toString());
        }
        return doc.outerHtml();
    }

    private static boolean wins(Declaration candidate, Declaration existing) {
        if (candidate.important() != existing.important()) {
            return candidate.important();
        }
        for (int i = 0; i < 3; i++) {
            if (candidate.specificity()[i] != existing.specificity()[i]) {
                return candidate.specificity()[i] > existing.specificity()[i];
            }
        }
        return candidate.order() > existing.order();
    }

    static int[] specificity(String selector) {
        String s = selector.replaceAll("\"[^\"]*\"|'[^']*'", "\"\"");
        int ids = count(ID, s);
        int classes = count(CLASS_ATTR_PSEUDO, s);
        int types = 0;
        Matcher m = TYPE.matcher(s.replaceAll("\\[[^]]*]", "").replaceAll("[#.:][\\w-]+", ""));
        while (m.find()) {
            types++;
        }
        return new int[] {ids, classes, types};
    }

    private static int count(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** CSS をトップレベルの規則に分割する（@ 規則は除く）。 */
    private static List<String> rules(String css) {
        List<String> rules = new ArrayList<>();
        String text = css.replaceAll("/\\*[\\s\\S]*?\\*/", "");
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    String rule = text.substring(start, i + 1).trim();
                    if (!rule.startsWith("@") && rule.indexOf('{') > 0) {
                        rules.add(rule);
                    }
                    start = i + 1;
                }
            }
        }
        return rules;
    }

    private static List<String[]> declarations(String body) {
        List<String[]> result = new ArrayList<>();
        for (String decl : body.split(";")) {
            int colon = decl.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String property = decl.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = decl.substring(colon + 1).trim();
            if (!property.isEmpty() && !value.isEmpty()) {
                result.add(new String[] {property, value});
            }
        }
        return result;
    }
}
