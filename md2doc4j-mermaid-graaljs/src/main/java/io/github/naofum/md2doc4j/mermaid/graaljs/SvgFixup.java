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

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * mermaid.js が出力する SVG を Batik（SVG 1.1 / CSS2）で描画できる形に補正する。
 */
final class SvgFixup {

    private static final String SVG_NS = "http://www.w3.org/2000/svg";

    private static final Pattern AT_RULE_BLOCK = Pattern.compile("@(?:keyframes|-webkit-keyframes|media|supports)[^{]*\\{(?:[^{}]*\\{[^{}]*\\})*[^{}]*\\}");
    private static final Pattern UNSUPPORTED_DECLARATION = Pattern.compile(
            "(?<=[{;])\\s*(?:animation[\\w-]*|transition[\\w-]*|filter\\s*:\\s*(?!url\\(|none)"
                    + "|[\\w-]+\\s*:[^;{}]*(?:var\\(|calc\\(|drop-shadow\\())[^;{}]*;?");
    /** 基準線の CSS の宣言（SVG 1.1 にない値を置き換える）。 */
    private static final Pattern BASELINE_DECLARATION = Pattern.compile(
            "(?i)(?<=^|[{;\\s])((?:dominant|alignment)-baseline)\\s*:\\s*([\\w-]+)\\s*(?:!important)?\\s*(?:;|(?=}|$))");
    /** 色を指定する CSS の宣言（透明度を別のプロパティに分ける）。 */
    private static final Pattern COLOR_DECLARATION = Pattern.compile(
            "(?i)(?<=^|[{;\\s])([\\w-]+)\\s*:\\s*((?:rgba?|hsla?)\\([^()]*\\))\\s*(!important)?\\s*(;|(?=}|$))");
    private static final Pattern ROOT_RULE = Pattern.compile(":root\\s*\\{[^}]*\\}");
    /** SVG 1.1 の CSS では不正な値（HTML 用の display 値、transparent の色など）。 */
    private static final Pattern UNSUPPORTED_VALUE = Pattern.compile(
            "(?<=^|[{;])\\s*(?:display\\s*:\\s*(?:inline-block|inline-flex|flex|grid|inline-grid|contents|table-caption)"
                    + "|[\\w-]*color\\s*:\\s*transparent"
                    + "|[\\w-]+\\s*:\\s*(?:revert|revert-layer|unset|initial))\\s*(?:!important)?\\s*;?");
    /** CSS2 の SAC パーサーが解釈できないセレクター（CSS3 の属性演算子、否定、擬似要素、兄弟結合子）。 */
    private static final Pattern UNSUPPORTED_SELECTOR = Pattern.compile("[$^*|]=|:not\\(|::|~|:(?:nth|first-of|last-of|only-of|has|is|where)");
    /** 色や基準線を指定できる属性。 */
    private static final List<String> PRESENTATION_ATTRIBUTES = List.of(
            "style", "fill", "stroke", "stop-color", "flood-color", "lighting-color", "color",
            "alignment-baseline", "dominant-baseline");

    private SvgFixup() {
    }

    static String fix(String svg) throws Exception {
        Document doc = parse(svg);
        Element root = doc.getDocumentElement();
        convertDropShadows(doc);
        for (Element style : elements(root, "style")) {
            style.setTextContent(fixCss(style.getTextContent()));
        }
        for (Element rect : elements(root, "rect")) {
            fixLength(rect, "width");
            fixLength(rect, "height");
        }
        fixStartReverseMarkers(doc);
        removeForeignObjectsInSwitch(root);
        for (Element e : elements(root, "*")) {
            fixAttributes(e);
        }
        return serialize(doc);
    }

    /**
     * {@code <switch>} の中の foreignObject（HTML のラベル）を除き、代わりの {@code <text>} が使われるようにする。
     * Batik・Word は foreignObject を描画できないが、{@code <switch>} では最初の子として選んでしまう（journey 図など）。
     */
    private static void removeForeignObjectsInSwitch(Element root) {
        for (Element sw : elements(root, "switch")) {
            boolean removed = false;
            for (Element child : elements(sw, "foreignObject")) {
                if (child.getParentNode() == sw) {
                    sw.removeChild(child);
                    removed = true;
                }
            }
            if (!removed) {
                continue;
            }
            // 代わりの text は図形と同じクラスで塗られることがある（journey の区分名）ため、文字色を明示する
            for (Element text : elements(sw, "text")) {
                String style = text.getAttribute("style").trim();
                if (!style.matches("(?s).*(^|;)\\s*fill\\s*:.*")) {
                    text.setAttribute("style", (style.isEmpty() || style.endsWith(";") ? style : style + ";")
                            + "fill:#333333");
                }
            }
        }
    }

    /**
     * SVG 2 の {@code orient="auto-start-reverse"} を、Batik が解釈できる {@code auto} にする。
     * 始点（marker-start）で使われている場合は、中身を 180 度回転したマーカーを別に作って参照先を差し替える。
     */
    private static void fixStartReverseMarkers(Document doc) {
        Element root = doc.getDocumentElement();
        List<Element> all = elements(root, "*");
        for (Element marker : elements(root, "marker")) {
            if (!"auto-start-reverse".equals(marker.getAttribute("orient"))) {
                continue;
            }
            marker.setAttribute("orient", "auto");
            String id = marker.getAttribute("id");
            if (id.isEmpty()) {
                continue;
            }
            String reference = "url(#" + id + ")";
            List<Element> users = new ArrayList<>();
            for (Element e : all) {
                if (reference.equals(e.getAttribute("marker-start").trim())
                        || e.getAttribute("style").replace(" ", "").contains("marker-start:" + reference)) {
                    users.add(e);
                }
            }
            if (users.isEmpty()) {
                continue;
            }
            String startId = id + "-md2doc4j-start";
            Element reversed = (Element) marker.cloneNode(true);
            reversed.setAttribute("id", startId);
            Element group = svg(doc, "g");
            group.setAttribute("transform", "rotate(180 " + attr(marker, "refX", "0") + " " + attr(marker, "refY", "0") + ")");
            while (reversed.getFirstChild() != null) {
                group.appendChild(reversed.getFirstChild());
            }
            reversed.appendChild(group);
            marker.getParentNode().insertBefore(reversed, marker.getNextSibling());
            String startReference = "url(#" + startId + ")";
            for (Element e : users) {
                if (e.hasAttribute("marker-start")) {
                    e.setAttribute("marker-start", startReference);
                }
                if (e.hasAttribute("style")) {
                    e.setAttribute("style", e.getAttribute("style").replace(reference, startReference));
                }
            }
        }
    }

    private static void fixAttributes(Element e) {
        for (String name : PRESENTATION_ATTRIBUTES) {
            if (!e.hasAttribute(name)) {
                continue;
            }
            String value = e.getAttribute(name);
            if (name.equals("style")) {
                String fixed = UNSUPPORTED_DECLARATION.matcher(";" + value).replaceAll("");
                fixed = fixValues(fixed.startsWith(";") ? fixed.substring(1) : fixed);
                e.setAttribute(name, fixed);
            } else if (name.endsWith("baseline")) {
                String fixed = baseline(value);
                if (fixed == null) {
                    e.removeAttribute(name);
                } else {
                    e.setAttribute(name, fixed);
                }
            } else if ((name.equals("fill") || name.equals("stroke")) && value.equals("transparent")) {
                e.setAttribute(name, "none");
            } else if (CssColors.hasInvalid(value)) {
                // NaN などを含む色はブラウザでも無効になる（既定の色で描かれる）
                e.removeAttribute(name);
            } else {
                Matcher m = CssColors.FUNCTION.matcher(value.trim());
                CssColors.Color color = m.matches() ? CssColors.parse(m.group(1), m.group(2)) : null;
                String opacity = CssColors.OPACITY_PROPERTY.get(name);
                if (color != null && color.alpha() < 1 && opacity != null && !e.hasAttribute(opacity)) {
                    e.setAttribute(opacity, format(color.alpha()));
                }
                e.setAttribute(name, CssColors.replaceAll(value));
            }
        }
        // 空の表示属性は Batik では不正な値になる
        for (String name : List.of("font-weight", "font-size", "font-family", "font-style", "fill", "stroke")) {
            if (e.hasAttribute(name) && e.getAttribute(name).isBlank()) {
                e.removeAttribute(name);
            }
        }
    }

    /**
     * SVG 2 では省略・負の値も許される長さ属性を、Batik が受け付ける値にする。
     */
    private static void fixLength(Element e, String name) {
        String v = e.getAttribute(name).trim();
        if (v.isEmpty() || v.equals("auto")) {
            e.setAttribute(name, "0");
            return;
        }
        try {
            if (Double.parseDouble(v.replaceAll("px$", "")) < 0) {
                e.setAttribute(name, "0");
            }
        } catch (NumberFormatException ex) {
            // 単位付き（%, em など）はそのまま
        }
    }

    static String fixCss(String css) {
        String result = css.replaceAll("/\\*[\\s\\S]*?\\*/", "");
        result = AT_RULE_BLOCK.matcher(result).replaceAll("");
        result = ROOT_RULE.matcher(result).replaceAll("");
        result = UNSUPPORTED_DECLARATION.matcher(result).replaceAll("");
        StringBuilder out = new StringBuilder();
        for (String rule : result.split("}")) {
            int open = rule.indexOf('{');
            if (open < 0) {
                continue;
            }
            List<String> selectors = new ArrayList<>();
            for (String selector : rule.substring(0, open).split(",")) {
                String s = selector.trim();
                if (!s.isEmpty() && !UNSUPPORTED_SELECTOR.matcher(s).find()) {
                    selectors.add(s);
                }
            }
            if (selectors.isEmpty()) {
                continue;
            }
            out.append(String.join(",", selectors)).append('{')
                    .append(fixValues(rule.substring(open + 1))).append('}');
        }
        return out.toString();
    }

    /**
     * CSS3 の色表記（rgba / hsl / hsla）と、Batik が受け付けない値を置き換える。
     */
    static String fixValues(String text) {
        String result = colorDeclarations(text);
        result = CssColors.replaceAll(result);
        result = baselineDeclarations(result);
        result = result.replaceAll("\\b(fill|stroke)\\s*:\\s*transparent", "$1:none");
        result = UNSUPPORTED_VALUE.matcher(result).replaceAll("");
        return result;
    }

    /**
     * 色の宣言を {@code #rrggbb} にし、透明度は {@code fill-opacity} などに分ける。解釈できない色（NaN など）の宣言は除く。
     */
    private static String colorDeclarations(String text) {
        Matcher m = COLOR_DECLARATION.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String property = m.group(1).toLowerCase(Locale.ROOT);
            Matcher f = CssColors.FUNCTION.matcher(m.group(2));
            CssColors.Color color = f.matches() ? CssColors.parse(f.group(1), f.group(2)) : null;
            String important = m.group(3) != null ? "!important" : "";
            String replacement;
            if (color == null) {
                replacement = "";
            } else {
                replacement = property + ":" + color.hex() + important + ";";
                String opacity = CssColors.OPACITY_PROPERTY.get(property);
                if (color.alpha() < 1 && opacity != null) {
                    replacement += opacity + ":" + format(color.alpha()) + important + ";";
                }
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String format(double value) {
        String s = String.format(Locale.ROOT, "%.3f", value);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /**
     * SVG 1.1 の dominant-baseline / alignment-baseline の値にする。対応する値がなければ {@code null}（宣言を除く）。
     */
    static String baseline(String value) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "central" -> "middle";
            case "text-top" -> "text-before-edge";
            case "text-bottom" -> "text-after-edge";
            case "auto", "use-script", "no-change", "reset-size", "ideographic", "alphabetic", "hanging",
                 "mathematical", "middle", "text-after-edge", "text-before-edge", "before-edge", "after-edge",
                 "baseline", "inherit" -> v;
            default -> null;
        };
    }

    private static String baselineDeclarations(String text) {
        Matcher m = BASELINE_DECLARATION.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String fixed = baseline(m.group(2));
            m.appendReplacement(sb, Matcher.quoteReplacement(fixed == null ? "" : m.group(1) + ":" + fixed + ";"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * SVG 2 の feDropShadow を SVG 1.1 の同等なフィルター（ぼかし・移動・着色・合成）に置き換える。
     */
    private static void convertDropShadows(Document doc) {
        for (Element shadow : elements(doc.getDocumentElement(), "feDropShadow")) {
            Node filter = shadow.getParentNode();
            String dx = attr(shadow, "dx", "2");
            String dy = attr(shadow, "dy", "2");
            String std = attr(shadow, "stdDeviation", "2");
            String color = attr(shadow, "flood-color", "#000000");
            String opacity = attr(shadow, "flood-opacity", "1");

            Element blur = svg(doc, "feGaussianBlur");
            blur.setAttribute("in", "SourceAlpha");
            blur.setAttribute("stdDeviation", std);
            blur.setAttribute("result", "md2doc4jBlur");
            Element offset = svg(doc, "feOffset");
            offset.setAttribute("in", "md2doc4jBlur");
            offset.setAttribute("dx", dx);
            offset.setAttribute("dy", dy);
            offset.setAttribute("result", "md2doc4jOffset");
            Element flood = svg(doc, "feFlood");
            flood.setAttribute("flood-color", color);
            flood.setAttribute("flood-opacity", opacity);
            flood.setAttribute("result", "md2doc4jFlood");
            Element composite = svg(doc, "feComposite");
            composite.setAttribute("in", "md2doc4jFlood");
            composite.setAttribute("in2", "md2doc4jOffset");
            composite.setAttribute("operator", "in");
            composite.setAttribute("result", "md2doc4jShadow");
            Element merge = svg(doc, "feMerge");
            Element shadowNode = svg(doc, "feMergeNode");
            shadowNode.setAttribute("in", "md2doc4jShadow");
            Element sourceNode = svg(doc, "feMergeNode");
            sourceNode.setAttribute("in", "SourceGraphic");
            merge.appendChild(shadowNode);
            merge.appendChild(sourceNode);

            for (Element e : List.of(blur, offset, flood, composite, merge)) {
                filter.insertBefore(e, shadow);
            }
            filter.removeChild(shadow);
        }
    }

    private static Element svg(Document doc, String name) {
        return doc.createElementNS(SVG_NS, name);
    }

    private static String attr(Element e, String name, String def) {
        String v = e.getAttribute(name);
        return v.isEmpty() ? def : v;
    }

    private static List<Element> elements(Element root, String localName) {
        NodeList list = root.getElementsByTagNameNS("*", localName);
        List<Element> result = new ArrayList<>(list.getLength());
        for (int i = 0; i < list.getLength(); i++) {
            result.add((Element) list.item(i));
        }
        return result;
    }

    private static Document parse(String svg) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        return builder.parse(new InputSource(new StringReader(svg)));
    }

    private static String serialize(Document doc) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        Transformer transformer = factory.newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter out = new StringWriter();
        transformer.transform(new DOMSource(doc), new StreamResult(out));
        return out.toString();
    }
}
