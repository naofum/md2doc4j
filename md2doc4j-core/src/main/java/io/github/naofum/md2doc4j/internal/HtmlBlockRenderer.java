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

import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTHyperlink;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 中の HTML ブロックを出力する（README によくある範囲の HTML）。
 *
 * <ul>
 *   <li>段落: {@code p}, {@code div}, {@code center} など（{@code align} 属性・{@code text-align} に対応）</li>
 *   <li>見出し {@code h1}〜{@code h6}、{@code hr}、{@code pre}、{@code ul} / {@code ol} / {@code li}</li>
 *   <li>表 {@code table}（{@code colspan} / {@code rowspan}、セルの中のブロック・入れ子の表。{@link HtmlTableRenderer}）</li>
 *   <li>{@code details} / {@code summary}（要約を太字の段落にし、中身はそのまま出力）</li>
 *   <li>インライン: {@code img}, {@code a}, {@code br}, {@code b} / {@code strong}, {@code i} / {@code em},
 *       {@code code}, {@code kbd}, {@code sup}, {@code sub}, {@code s} / {@code del}, {@code u} / {@code ins}, {@code mark}</li>
 * </ul>
 * <p>動画・フォームなどは出力せず警告する。</p>
 */
final class HtmlBlockRenderer {

    private static final Set<String> BLOCKS = Set.of(
            "p", "div", "center", "section", "article", "header", "footer", "main", "aside", "nav", "figure",
            "figcaption", "address", "details", "summary", "dl", "dt", "dd", "blockquote", "body", "picture");
    private static final Set<String> SKIP = Set.of(
            "script", "style", "template", "noscript", "head", "title", "meta", "link", "source", "track");
    private static final Set<String> UNSUPPORTED = Set.of(
            "iframe", "video", "audio", "object", "embed", "svg", "math", "canvas", "form", "input",
            "button", "select", "textarea");
    private static final Pattern TEXT_ALIGN = Pattern.compile("(?i)text-align\\s*:\\s*(left|right|center|justify)");
    private static final Pattern HEADING = Pattern.compile("h([1-6])");
    /** CSS の改ページ指定（{@code page-break-before: always}, {@code break-after: page} など） */
    private static final Pattern PAGE_BREAK = Pattern.compile(
            "(?i)(?:page-)?break-(before|after)\\s*:\\s*(?:always|page|left|right)");

    private final DocxRenderer renderer;
    /** まとめた HTML の中の Markdown のノード（目印の要素の番号の順） */
    private final List<org.commonmark.node.Node> markdown;
    private final Deque<ParagraphAlignment> alignments = new ArrayDeque<>();
    private XWPFParagraph open;
    /** 出力中の表のセル（入れ子の表の作成先）。セルの外では {@code null} */
    private XWPFTableCell currentCell;

    /** まとめた HTML の中で Markdown のノードの位置を表す要素（jsoup は未知の要素をそのまま残す） */
    private static final String MARKDOWN_TAG = "md2doc4j-markdown";

    HtmlBlockRenderer(DocxRenderer renderer) {
        this(renderer, List.of());
    }

    /**
     * @param markdown HTML の中の目印（{@link #markdownPlaceholder}）の位置に出力する Markdown のノード
     */
    HtmlBlockRenderer(DocxRenderer renderer, List<org.commonmark.node.Node> markdown) {
        this.renderer = renderer;
        this.markdown = markdown;
    }

    /** {@code index} 番目の Markdown のノードの位置を表す HTML。 */
    static String markdownPlaceholder(int index) {
        return "<" + MARKDOWN_TAG + " data-index=\"" + index + "\"></" + MARKDOWN_TAG + ">";
    }

    void render(String html) {
        XWPFParagraph saved = renderer.currentParagraph();
        try {
            Element body = Jsoup.parseBodyFragment(html).body();
            for (Node child : body.childNodes()) {
                node(child);
            }
        } finally {
            close();
            renderer.setCurrentParagraph(saved);
        }
    }

    private void node(Node node) {
        if (node instanceof TextNode text) {
            text(text);
        } else if (node instanceof Element element) {
            element(element);
        }
        // コメント・データノードは出力しない
    }

    private void text(TextNode node) {
        String text = node.getWholeText().replaceAll("[ \\t\\r\\n\\f]+", " ");
        if (open == null) {
            text = text.stripLeading();
            if (text.isEmpty()) {
                return;
            }
        }
        if (!text.isEmpty()) {
            ensureParagraph();
            renderer.addText(text);
        }
    }

    private void element(Element e) {
        String name = e.normalName();
        if (name.equals(MARKDOWN_TAG)) {
            markdownNode(e);
            return;
        }
        if (SKIP.contains(name)) {
            return;
        }
        if (UNSUPPORTED.contains(name)) {
            renderer.warn("HTML <" + name + "> is not converted");
            return;
        }
        Matcher heading = HEADING.matcher(name);
        if (heading.matches()) {
            close();
            open = renderer.newBlock(StyleResolver.heading(Integer.parseInt(heading.group(1))));
            applyAlignment(e);
            renderer.setCurrentParagraph(open);
            children(e);
            close();
            return;
        }
        switch (name) {
            case "br" -> {
                ensureParagraph();
                renderer.addBreak();
            }
            case "img" -> {
                if (open == null) {
                    open = renderer.newBlock(StyleResolver.FIGURE);
                    applyAlignment(null);
                    renderer.setCurrentParagraph(open);
                }
                renderer.addImage(e.attr("src"), e.attr("alt"), emptyToNull(e.attr("width")),
                        emptyToNull(e.attr("height")));
            }
            case "hr" -> {
                close();
                renderer.newBlock(StyleResolver.HORIZONTAL_RULE);
            }
            case "pre" -> {
                close();
                renderer.writeCodeBlock(e.wholeText());
            }
            case "ul", "ol" -> list(e, "ol".equals(name));
            case "table" -> table(e);
            case "li" -> {
                // ul / ol の外の li は段落として扱う
                block(e);
            }
            case "a" -> link(e);
            case "summary" -> {
                renderer.format().bold++;
                block(e);
                renderer.format().bold--;
            }
            default -> {
                if (BLOCKS.contains(name)) {
                    block(e);
                } else if (renderer.format().applyTag(name, true)) {
                    children(e);
                    renderer.format().applyTag(name, false);
                } else {
                    // span, font, small, abbr など: 中身だけを出力する
                    children(e);
                }
            }
        }
    }

    private void block(Element e) {
        close();
        Matcher pageBreak = PAGE_BREAK.matcher(e.attr("style"));
        boolean breakAfter = false;
        while (pageBreak.find()) {
            if (pageBreak.group(1).equalsIgnoreCase("before")) {
                renderer.requestPageBreak();
            } else {
                breakAfter = true;
            }
        }
        ParagraphAlignment alignment = alignment(e);
        if (alignment != null) {
            alignments.push(alignment);
        }
        children(e);
        close();
        if (alignment != null) {
            alignments.pop();
        }
        if (breakAfter) {
            renderer.requestPageBreak();
        }
    }

    private void list(Element e, boolean ordered) {
        close();
        Integer start = null;
        if (ordered) {
            start = 1;
            try {
                if (e.hasAttr("start")) {
                    start = Integer.parseInt(e.attr("start").trim());
                }
            } catch (NumberFormatException ignored) {
                // 既定の 1 から
            }
        }
        renderer.beginList(start);
        for (Element item : e.children()) {
            if (!"li".equals(item.normalName())) {
                continue;
            }
            renderer.beginListItem();
            children(item);
            close();
            renderer.endListItem();
        }
        renderer.endList();
    }

    /** 目印の位置に Markdown のノードを出力する（セルの中ならセルの段落として）。 */
    private void markdownNode(Element e) {
        int index;
        try {
            index = Integer.parseInt(e.attr("data-index"));
        } catch (NumberFormatException ex) {
            return;
        }
        if (index < 0 || index >= markdown.size()) {
            return;
        }
        close();
        renderer.renderMarkdown(markdown.get(index));
        renderer.setCurrentParagraph(null);
    }

    private void table(Element e) {
        close();
        if (renderer.inFootnote()) {
            renderer.warn("Tables in footnotes are not supported");
            return;
        }
        new HtmlTableRenderer(renderer, new HtmlTableRenderer.CellRenderer() {
            @Override
            public void render(Element cell, XWPFTableCell target, int width, ParagraphAlignment alignment,
                               boolean header) {
                renderCell(cell, target, width, alignment, header);
            }

            @Override
            public String text(Element cell) {
                return cellText(cell);
            }
        }).render(e, currentCell);
    }

    /** セルの文字（目印の位置の Markdown の文字を含める）。 */
    private String cellText(Element cell) {
        StringBuilder sb = new StringBuilder(cell.text());
        for (Element placeholder : cell.getElementsByTag(MARKDOWN_TAG)) {
            try {
                int index = Integer.parseInt(placeholder.attr("data-index"));
                if (index >= 0 && index < markdown.size()) {
                    // 長い文は折り返されるため、列幅の比率は columnWidths で上限を設けている
                    sb.append(' ').append(HeadingAnchors.textOf(markdown.get(index)));
                }
            } catch (NumberFormatException ignored) {
                // 目印でない
            }
        }
        return sb.toString();
    }

    /** セルの中身（文字・段落・リスト・画像・入れ子の表）を、セルの段落として出力する。 */
    private void renderCell(Element cell, XWPFTableCell target, int width, ParagraphAlignment alignment,
                            boolean header) {
        XWPFTableCell savedCell = currentCell;
        DocxRenderer.CellState state = renderer.enterCell(target, width);
        currentCell = target;
        if (alignment != null) {
            alignments.push(alignment);
        }
        if (header) {
            renderer.format().bold++;
        }
        try {
            children(cell);
            close();
        } finally {
            if (header) {
                renderer.format().bold--;
            }
            if (alignment != null) {
                alignments.pop();
            }
            currentCell = savedCell;
            renderer.exitCell(state);
        }
    }

    private void link(Element e) {
        ensureParagraph();
        CTHyperlink created = null;
        if (!renderer.inHyperlink() && e.hasAttr("href")) {
            created = renderer.createHyperlink(e.attr("href"));
            if (created != null) {
                renderer.setHyperlink(created);
            }
        }
        children(e);
        if (created != null) {
            renderer.endHyperlink();
        }
    }

    private void children(Element e) {
        for (Node child : e.childNodes()) {
            node(child);
        }
    }

    private void ensureParagraph() {
        if (open == null) {
            open = renderer.newBlock(StyleResolver.NORMAL);
            applyAlignment(null);
            renderer.setCurrentParagraph(open);
        }
    }

    private void applyAlignment(Element e) {
        ParagraphAlignment alignment = e != null ? alignment(e) : null;
        if (alignment == null) {
            alignment = alignments.peek();
        }
        if (alignment != null) {
            open.setAlignment(alignment);
        }
    }

    private void close() {
        if (open != null) {
            open = null;
            renderer.setCurrentParagraph(null);
        }
    }

    private static ParagraphAlignment alignment(Element e) {
        String value = e.attr("align");
        if (value.isEmpty()) {
            Matcher m = TEXT_ALIGN.matcher(e.attr("style"));
            value = m.find() ? m.group(1) : "";
        }
        if ("center".equals(e.normalName())) {
            value = "center";
        }
        return alignment(value);
    }

    /** {@code align} 属性・{@code text-align} の値（{@code center} など）を段落の配置にする。 */
    static ParagraphAlignment alignment(String value) {
        return switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "center" -> ParagraphAlignment.CENTER;
            case "right" -> ParagraphAlignment.RIGHT;
            case "left" -> ParagraphAlignment.LEFT;
            case "justify" -> ParagraphAlignment.BOTH;
            default -> null;
        };
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
