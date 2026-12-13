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

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.LineSpacingRule;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFFootnote;
import org.apache.poi.xwpf.usermodel.XWPFFootnotes;
import org.apache.poi.xwpf.usermodel.XWPFHyperlinkRun;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPicture;
import org.apache.poi.xwpf.usermodel.XWPFRelation;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.ext.footnotes.FootnoteReference;
import org.commonmark.ext.gfm.alerts.Alert;
import org.commonmark.ext.gfm.strikethrough.Strikethrough;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableHead;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.CustomNode;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.openxmlformats.schemas.drawingml.x2006.wordprocessingDrawing.CTInline;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBookmark;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTDrawing;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTFtnEdn;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTHyperlink;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNumPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblGrid;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTText;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STFtnEdn;
import org.apache.xmlbeans.impl.xb.xmlschema.SpaceAttribute;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * commonmark の AST を巡回して {@link XWPFDocument} に書き込む。
 */
public final class DocxRenderer extends AbstractVisitor {

    /** 引用 1 段あたりの字下げ（twip）。 */
    static final int QUOTE_INDENT = 420;
    private static final int CODE_TAB_SIZE = 4;
    private static final Pattern BR = Pattern.compile("(?i)<br\\s*/?>");
    private static final Pattern TAG = Pattern.compile("(?s)<(/?)([A-Za-z][A-Za-z0-9-]*)([^>]*)>");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("(?i)^([^:?#]+)\\.(md|markdown)(#.*)?$");
    private static final String CHECKED = "\u2611 ";
    private static final String UNCHECKED = "\u2610 ";
    private static final Map<String, String> ALERT_COLORS = Map.of(
            "NOTE", "0969DA", "TIP", "1A7F37", "IMPORTANT", "8250DF", "WARNING", "9A6700", "CAUTION", "CF222E");
    /** 目次の位置を表す段落（{@code [[_TOC_]]} は強調が除かれて {@code [[TOC]]} になる） */
    private static final Set<String> TOC_MARKERS = Set.of("[toc]", "[[toc]]", "${toc}");
    /** 改ページを表す段落 */
    private static final Set<String> PAGE_BREAK_MARKERS = Set.of("\\newpage", "\\pagebreak");
    /** 目次・改ページを表す HTML のコメント（{@code <!-- toc -->} 〜 {@code <!-- tocstop -->} は markdown-toc の形式） */
    private static final Pattern COMMENT_MARKER = Pattern.compile(
            "(?is)\\s*<!--\\s*(toc|tocstop|pagebreak|page-break|newpage)\\s*-->\\s*");
    private static final Pattern HTML_COMMENT = Pattern.compile("(?s)<!--.*?-->");
    /** {@code <table ...>}（group(1) が空）と {@code </table>}（group(1) が {@code /}） */
    private static final Pattern TABLE_TAG = Pattern.compile("(?i)<(/?)table(?=[\\s>/])");

    private final XWPFDocument document;
    private final Path baseDirectory;
    private final DiagramRenderer diagramRenderer;
    private final List<String> warnings;
    private final RenderOptions options;
    private final StyleResolver styles;
    private final ListNumbering numbering;
    private final PageLayout page;

    private HeadingAnchors anchors;
    private final Map<String, FootnoteDefinition> footnoteDefinitions = new HashMap<>();
    private long nextBookmarkId;

    // ---- ブロックの文脈 ----
    private final Deque<BigInteger> lists = new ArrayDeque<>();
    private int quoteDepth;
    /** Alerts の中なら、その段落スタイル（内蔵 styleId） */
    private String alertStyle;
    /** 脚注の中を出力中 */
    private boolean inFootnote;
    /** リスト項目の最初の段落に番号を付ける必要がある */
    private boolean pendingItemNumber;
    /** タスクリスト項目の最初の段落の先頭に付けるチェックボックス */
    private String pendingTaskPrefix;
    /** 段落の作成先（本文・表のセル・脚注） */
    private Supplier<XWPFParagraph> paragraphs;
    /** 罫線付きの段落スタイル（文書の styleId） */
    private final Set<String> borderedStyles = new HashSet<>();
    /** 直前に作ったブロックの段落 */
    private XWPFParagraph lastBlock;
    /** 本文の段落の作成先 */
    private final Supplier<XWPFParagraph> bodyParagraphs;
    /** 次に作る本文のブロックの前で改ページする */
    private boolean pageBreakPending;
    /** HTML の表のセルの中を出力中なら、そのセルの幅（twip）。セルの外では 0 */
    private int cellWidth;
    /** HTML の表のセルの中を出力中なら、そのセル（Markdown の表を入れ子にする先） */
    private XWPFTableCell cellTarget;
    /** セルの最初の（空の）段落がまだ使われていない */
    private boolean cellFirstParagraphFree;
    /** HTML の表にまとめて出力したため、巡回では飛ばすノード */
    private final Set<Node> consumed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    // ---- インラインの文脈 ----
    private XWPFParagraph paragraph;
    private CTHyperlink hyperlink;
    /** HTML の {@code <a>} で始まったリンク（{@code </a>} で終わる） */
    private boolean htmlHyperlink;
    private InlineFormat format = new InlineFormat();

    public DocxRenderer(XWPFDocument document, Path baseDirectory, DiagramRenderer diagramRenderer,
                        List<String> warnings) {
        this(document, baseDirectory, diagramRenderer, warnings, RenderOptions.defaults());
    }

    public DocxRenderer(XWPFDocument document, Path baseDirectory, DiagramRenderer diagramRenderer,
                        List<String> warnings, RenderOptions options) {
        this.document = document;
        this.baseDirectory = baseDirectory;
        this.diagramRenderer = diagramRenderer;
        this.warnings = warnings;
        this.options = options;
        this.styles = new StyleResolver(document, options.styleOverrides());
        this.numbering = new ListNumbering(document);
        this.page = PageLayout.of(document);
        this.paragraphs = document::createParagraph;
        this.bodyParagraphs = paragraphs;
    }

    public void render(Node ast) {
        boolean tocMarker = removeGeneratedToc(ast);
        anchors = HeadingAnchors.collect(ast);
        ast.accept(new AbstractVisitor() {
            @Override
            public void visit(CustomBlock block) {
                if (block instanceof FootnoteDefinition definition) {
                    footnoteDefinitions.putIfAbsent(definition.getLabel().toLowerCase(Locale.ROOT), definition);
                }
                visitChildren(block);
            }
        });
        if (options.cover() != null) {
            writeCover(options.cover());
        } else if (options.title() != null && !options.title().isBlank()) {
            newBlock(StyleResolver.TITLE).createRun().setText(options.title().strip());
        }
        if (options.toc().atStart() && !tocMarker) {
            writeToc();
        }
        ast.accept(this);
    }

    /**
     * markdown-toc などで生成された目次（{@code <!-- toc -->} と {@code <!-- tocstop -->} の間）を取り除く。
     * Word の目次に置き換えるため。
     *
     * @return 目次の位置の指定（{@code [TOC]} や {@code <!-- toc -->}）があるか
     */
    private static boolean removeGeneratedToc(Node ast) {
        boolean marker = false;
        for (Node node = ast.getFirstChild(); node != null; node = node.getNext()) {
            String comment = commentMarker(node);
            if (isTocMarker(node)) {
                marker = true;
            }
            if (!"toc".equals(comment)) {
                continue;
            }
            Node stop = node.getNext();
            while (stop != null && !"tocstop".equals(commentMarker(stop))) {
                stop = stop.getNext();
            }
            if (stop != null) {
                for (Node n = node.getNext(); n != stop; ) {
                    Node next = n.getNext();
                    n.unlink();
                    n = next;
                }
            }
        }
        return marker;
    }

    private static boolean isTocMarker(Node node) {
        if ("toc".equals(commentMarker(node))) {
            return true;
        }
        String text = node instanceof Paragraph ? paragraphText(node) : null;
        return text != null && TOC_MARKERS.contains(text);
    }

    private static String commentMarker(Node node) {
        if (node instanceof HtmlBlock html) {
            Matcher m = COMMENT_MARKER.matcher(html.getLiteral());
            if (m.matches()) {
                String marker = m.group(1).toLowerCase(Locale.ROOT);
                return marker.equals("toc") || marker.equals("tocstop") ? marker : "pagebreak";
            }
        }
        return null;
    }

    /** 文字（と強調）だけの段落の文字。リンクなどを含む場合は {@code null}。 */
    private static String paragraphText(Node paragraph) {
        for (Node n = paragraph.getFirstChild(); n != null; n = n.getNext()) {
            if (!(n instanceof Text || n instanceof Emphasis)) {
                return null;
            }
        }
        return HeadingAnchors.textOf(paragraph).strip().toLowerCase(Locale.ROOT);
    }

    // ======================================================================
    // ブロック
    // ======================================================================

    @Override
    public void visit(Heading heading) {
        if (heading.getLevel() <= options.pageBreakBeforeHeading() && !inFootnote && lists.isEmpty()
                && quoteDepth == 0 && alertStyle == null) {
            requestPageBreak();
        }
        XWPFParagraph p = newBlock(StyleResolver.heading(heading.getLevel()));
        String bookmark = inFootnote ? null : anchors.bookmarkFor(heading);
        BigInteger id = BigInteger.valueOf(nextBookmarkId++);
        if (bookmark != null) {
            CTBookmark start = p.getCTP().addNewBookmarkStart();
            start.setId(id);
            start.setName(bookmark);
        }
        inline(p, heading);
        if (bookmark != null) {
            p.getCTP().addNewBookmarkEnd().setId(id);
        }
    }

    @Override
    public void visit(Paragraph node) {
        if (!inFootnote && paragraphs == bodyParagraphs) {
            String text = paragraphText(node);
            if (text != null && TOC_MARKERS.contains(text)) {
                writeToc();
                return;
            }
            if (text != null && PAGE_BREAK_MARKERS.contains(text)) {
                requestPageBreak();
                return;
            }
        }
        boolean figure = node.getFirstChild() instanceof Image && node.getFirstChild() == node.getLastChild();
        XWPFParagraph p = newBlock(figure ? StyleResolver.FIGURE : StyleResolver.NORMAL);
        inline(p, node);
    }

    @Override
    public void visit(BlockQuote blockQuote) {
        if (quoteDepth == 0 && alertStyle == null) {
            separateFrom();
        }
        quoteDepth++;
        visitChildren(blockQuote);
        quoteDepth--;
    }

    /**
     * 直前の段落が罫線付きのスタイル（コード・引用・Alerts）なら、小さな空き段落を入れる。
     * Word は同じ罫線の段落が続くと 1 つの枠にまとめて表示し、違う罫線でも隙間なく接するため。
     */
    private void separateFrom() {
        if (lastBlock != null && lastBlock.getStyle() != null && borderedStyles.contains(lastBlock.getStyle())) {
            XWPFParagraph spacer = paragraphs.get();
            spacer.setStyle(styles.resolve(StyleResolver.NORMAL));
            spacer.setSpacingBefore(0);
            spacer.setSpacingAfter(0);
            spacer.setSpacingBetween(4, LineSpacingRule.EXACT);
            lastBlock = spacer;
        }
    }

    @Override
    public void visit(BulletList list) {
        beginList(null);
        visitChildren(list);
        endList();
    }

    @Override
    public void visit(OrderedList list) {
        Integer start = list.getMarkerStartNumber();
        beginList(start != null ? start : 1);
        visitChildren(list);
        endList();
    }

    /** @param start 番号付きリストの開始番号。箇条書きなら {@code null} */
    void beginList(Integer start) {
        if (pendingItemNumber || pendingTaskPrefix != null) {
            // 項目の最初の要素が入れ子のリスト（"- - a"）の場合、外側の項目の番号だけの段落を出す
            newBlock(StyleResolver.NORMAL);
        }
        lists.push(start == null ? numbering.bullet() : numbering.ordered(lists.size(), start));
    }

    void endList() {
        lists.pop();
    }

    @Override
    public void visit(ListItem item) {
        if (item.getFirstChild() instanceof TaskListItemMarker marker) {
            pendingTaskPrefix = marker.isChecked() ? CHECKED : UNCHECKED;
        } else {
            pendingItemNumber = true;
        }
        visitChildren(item);
        endListItem();
    }

    void beginListItem() {
        pendingItemNumber = true;
    }

    void endListItem() {
        if (pendingItemNumber || pendingTaskPrefix != null) {
            // 空の項目
            newBlock(StyleResolver.NORMAL);
        }
    }

    @Override
    public void visit(FencedCodeBlock codeBlock) {
        String language = DiagramBlocks.languageOf(codeBlock.getInfo());
        if (diagramRenderer != null && language != null && diagramRenderer.supports(language)) {
            if (inFootnote) {
                warnings.add("Diagrams in footnotes are not supported; the source is shown instead");
            } else {
                try {
                    RenderedDiagram diagram = diagramRenderer.render(
                            new DiagramRequest(language, codeBlock.getLiteral(), null, options.diagramOptions()));
                    XWPFParagraph p = newBlock(StyleResolver.FIGURE);
                    XWPFPicture picture = addPicture(p.createRun(), diagram.png(), Document.PICTURE_TYPE_PNG,
                            "diagram.png", diagram.width(), diagram.height(), language + " diagram");
                    if (options.embedSvg() && diagram.svg() != null) {
                        SvgEmbedder.addSvg(document, picture, diagram.svg());
                    }
                    return;
                } catch (DiagramRenderException | IOException | InvalidFormatException | RuntimeException e) {
                    DiagramRenderer used = diagramRenderer instanceof LanguageRoutingRenderer routing
                            && routing.rendererFor(language) != null ? routing.rendererFor(language) : diagramRenderer;
                    warnings.add("Failed to render " + language + " diagram with " + used.name()
                            + ": " + e.getMessage());
                }
            }
        }
        writeCodeBlock(codeBlock.getLiteral());
    }

    @Override
    public void visit(IndentedCodeBlock codeBlock) {
        writeCodeBlock(codeBlock.getLiteral());
    }

    void writeCodeBlock(String literal) {
        separateFrom();
        XWPFParagraph p = newBlock(StyleResolver.SOURCE_CODE);
        XWPFRun run = p.createRun();
        String[] lines = stripTrailingNewline(literal).split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                run.addBreak();
            }
            if (!lines[i].isEmpty()) {
                // タブは Word の既定のタブ位置（広い）ではなく、4 桁ごとの空白に展開する
                run.setText(expandTabs(lines[i]), run.getCTR().sizeOfTArray());
            }
        }
    }

    static String expandTabs(String line) {
        if (line.indexOf('\t') < 0) {
            return line;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\t') {
                do {
                    sb.append(' ');
                } while (sb.length() % CODE_TAB_SIZE != 0);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public void visit(ThematicBreak thematicBreak) {
        newBlock(StyleResolver.HORIZONTAL_RULE);
    }

    @Override
    public void visit(HtmlBlock htmlBlock) {
        String marker = commentMarker(htmlBlock);
        if (marker != null) {
            if (inFootnote || paragraphs != bodyParagraphs) {
                return;
            }
            switch (marker) {
                case "toc" -> writeToc();
                case "pagebreak" -> requestPageBreak();
                default -> {
                    // tocstop
                }
            }
            return;
        }
        if (renderSplitTable(htmlBlock)) {
            return;
        }
        new HtmlBlockRenderer(this).render(htmlBlock.getLiteral());
    }

    /**
     * 閉じていない {@code <table>} を含む HTML ブロックなら、{@code </table>} までの後続のノード（HTML ブロックと Markdown）を
     * まとめて 1 つの HTML として出力する。
     *
     * <p>GitHub の README によくある書き方（{@code <td>} の後に空行を入れてセルの中に Markdown を書く）では、
     * CommonMark の規則で HTML ブロックが空行で終わるため、表が複数の HTML ブロックと Markdown の段落に分かれる。
     * 間の Markdown は目印の要素に置き換え、セルの中で Markdown として出力する（D-045）。</p>
     *
     * @return まとめて出力した場合 {@code true}
     */
    private boolean renderSplitTable(HtmlBlock htmlBlock) {
        int depth = tableDepth(htmlBlock.getLiteral());
        if (depth <= 0) {
            return false;
        }
        StringBuilder html = new StringBuilder(htmlBlock.getLiteral());
        List<Node> markdown = new ArrayList<>();
        for (Node node = htmlBlock.getNext(); node != null && depth > 0; node = node.getNext()) {
            consumed.add(node);
            html.append('\n');
            if (node instanceof HtmlBlock next) {
                html.append(next.getLiteral());
                depth += tableDepth(next.getLiteral());
            } else {
                html.append(HtmlBlockRenderer.markdownPlaceholder(markdown.size()));
                markdown.add(node);
            }
        }
        if (depth > 0) {
            warnings.add("HTML <table> is not closed; the rest of the section is treated as part of the table");
        }
        new HtmlBlockRenderer(this, markdown).render(html.toString());
        return true;
    }

    /** {@code <table>} の数から {@code </table>} の数を引いたもの（コメントの中は数えない）。 */
    private static int tableDepth(String html) {
        String text = HTML_COMMENT.matcher(html).replaceAll("");
        int depth = 0;
        Matcher m = TABLE_TAG.matcher(text);
        while (m.find()) {
            depth += m.group(1).isEmpty() ? 1 : -1;
        }
        return depth;
    }

    /** HtmlBlockRenderer から: まとめた HTML の中の Markdown のノードを出力する。 */
    void renderMarkdown(Node node) {
        node.accept(this);
    }

    /** まとめて出力したため、巡回では飛ばすノード。 */
    @Override
    protected void visitChildren(Node parent) {
        Node node = parent.getFirstChild();
        while (node != null) {
            Node next = node.getNext();
            if (!consumed.contains(node)) {
                node.accept(this);
            }
            node = next;
        }
    }

    // ---- 表紙・目次・改ページ ----

    /** 表紙: 表題をページの上から 3 分の 1 ほどの位置に置き、副題・作成者などを続け、次の内容を新しいページから始める。 */
    private void writeCover(RenderOptions.Cover cover) {
        XWPFParagraph title = newBlock(StyleResolver.TITLE);
        title.setSpacingBefore(Math.max(0, page.textHeight() / 4));
        if (cover.title() != null) {
            title.createRun().setText(cover.title());
        }
        if (cover.subtitle() != null) {
            newBlock(StyleResolver.SUBTITLE).createRun().setText(cover.subtitle());
        }
        for (String line : cover.lines()) {
            newBlock(StyleResolver.COVER_TEXT).createRun().setText(line);
        }
        requestPageBreak();
    }

    /**
     * 目次（TOC フィールド）を出力する。フィールドの結果には見出しへのリンクを入れておき（ページ番号なし）、
     * Word でフィールドを更新するとページ番号付きの目次になる。
     */
    private void writeToc() {
        RenderOptions.TocOptions toc = options.toc();
        if (!toc.title().isBlank()) {
            newBlock(StyleResolver.TOC_HEADING).createRun().setText(toc.title().strip());
        }
        List<Heading> entries = anchors.headings().stream().filter(h -> h.getLevel() <= toc.depth()).toList();
        XWPFParagraph p = newBlock(StyleResolver.toc(entries.isEmpty() ? 1 : entries.get(0).getLevel()));
        fieldChar(p, STFldCharType.BEGIN);
        CTText instr = p.getCTP().addNewR().addNewInstrText();
        instr.setStringValue(" TOC \\o \"1-" + toc.depth() + "\" \\h \\z \\u ");
        instr.setSpace(SpaceAttribute.Space.PRESERVE);
        fieldChar(p, STFldCharType.SEPARATE);
        HeadingNumbering.Counter numbers = new HeadingNumbering.Counter(options.headingNumbers());
        int entry = 0;
        for (Heading heading : anchors.headings()) {
            // 目次に載らない深い見出しも数えて、番号を Word と合わせる
            String number = numbers.next(heading.getLevel());
            if (heading.getLevel() > toc.depth()) {
                continue;
            }
            if (entry++ > 0) {
                p = newBlock(StyleResolver.toc(heading.getLevel()));
            }
            CTHyperlink link = p.getCTP().addNewHyperlink();
            link.setAnchor(anchors.bookmarkFor(heading));
            CTText text = link.addNewR().addNewT();
            String label = HeadingAnchors.textOf(heading).strip();
            text.setStringValue(number.isEmpty() ? label : number + " " + label);
            text.setSpace(SpaceAttribute.Space.PRESERVE);
        }
        fieldChar(p, STFldCharType.END);
        if (toc.updateOnOpen()) {
            document.enforceUpdateFields();
        }
    }

    private static void fieldChar(XWPFParagraph p, STFldCharType.Enum type) {
        p.getCTP().addNewR().addNewFldChar().setFldCharType(type);
    }

    /** 次の本文のブロックを新しいページから始める。文書の先頭では何もしない。 */
    void requestPageBreak() {
        if (!document.getBodyElements().isEmpty()) {
            pageBreakPending = true;
        }
    }

    @Override
    public void visit(CustomBlock customBlock) {
        if (customBlock instanceof TableBlock table) {
            renderTable(table);
        } else if (customBlock instanceof Alert alert) {
            renderAlert(alert);
        } else if (customBlock instanceof FootnoteDefinition) {
            // 脚注の本文は参照の位置で出力する
        } else {
            visitChildren(customBlock);
        }
    }

    private void renderAlert(Alert alert) {
        String type = alert.getType().toUpperCase(Locale.ROOT);
        String saved = alertStyle;
        separateFrom();
        alertStyle = StyleResolver.alert(type);
        XWPFParagraph title = newBlock(StyleResolver.NORMAL);
        title.setKeepNext(true);
        XWPFRun run = title.createRun();
        run.setBold(true);
        run.setColor(ALERT_COLORS.getOrDefault(type, "0969DA"));
        run.setText(options.alertLabels().apply(type));
        visitChildren(alert);
        alertStyle = saved;
    }

    /**
     * ブロックの段落を作る。リスト・引用・Alerts・脚注の文脈に応じてスタイル・番号・字下げを設定する。
     *
     * @param style 内蔵スタイルの styleId
     */
    XWPFParagraph newBlock(String style) {
        XWPFParagraph p = paragraphs.get();
        lastBlock = p;
        if (pageBreakPending && paragraphs == bodyParagraphs) {
            p.setPageBreak(true);
            pageBreakPending = false;
        }
        int listIndent = lists.size() * ListNumbering.LEVEL_INDENT;
        String effective = style;
        boolean plain = StyleResolver.NORMAL.equals(style);
        if (plain && !lists.isEmpty()) {
            effective = StyleResolver.LIST_PARAGRAPH;
        } else if (plain && alertStyle != null) {
            effective = alertStyle;
        } else if (plain && quoteDepth > 0) {
            effective = StyleResolver.QUOTE;
        } else if (plain && inFootnote) {
            effective = StyleResolver.FOOTNOTE_TEXT;
        } else if (plain && cellWidth > 0) {
            effective = StyleResolver.TABLE_TEXT;
        }
        String styleId = styles.resolve(effective);
        p.setStyle(styleId);
        if (effective.equals(StyleResolver.SOURCE_CODE) || effective.equals(StyleResolver.QUOTE)
                || effective.equals(alertStyle)) {
            borderedStyles.add(styleId);
        }

        int quoteIndent = quoteDepth * QUOTE_INDENT;
        if (pendingItemNumber && !lists.isEmpty()) {
            pendingItemNumber = false;
            CTPPr pPr = p.getCTP().isSetPPr() ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
            CTNumPr numPr = pPr.addNewNumPr();
            numPr.addNewIlvl().setVal(BigInteger.valueOf(lists.size() - 1L));
            numPr.addNewNumId().setVal(lists.peek());
            if (quoteIndent > 0) {
                p.setIndentationLeft(listIndent + quoteIndent);
                p.setIndentationHanging(ListNumbering.LEVEL_INDENT);
            }
        } else if (pendingTaskPrefix != null && !lists.isEmpty()) {
            p.setIndentationLeft(listIndent + quoteIndent);
            XWPFRun box = p.createRun();
            box.setText(pendingTaskPrefix);
            pendingTaskPrefix = null;
        } else {
            int indent;
            if (effective.equals(StyleResolver.QUOTE)) {
                // 1 段目の引用の字下げは引用スタイル（テンプレート）に任せる
                indent = listIndent == 0 && quoteDepth == 1 ? 0 : listIndent + quoteIndent;
            } else if (effective.equals(alertStyle)) {
                // Alerts の字下げはスタイルに任せる（引用・リストの中では、その分を足す）
                indent = listIndent == 0 && quoteDepth == 0 ? 0 : listIndent + quoteIndent + QUOTE_INDENT;
            } else {
                indent = listIndent + quoteIndent;
            }
            if (indent > 0) {
                p.setIndentationLeft(indent);
            }
        }
        return p;
    }

    // ---- 表 ----

    private void renderTable(TableBlock tableBlock) {
        if (inFootnote) {
            warnings.add("Tables in footnotes are not supported");
            return;
        }
        List<TableRow> rows = new ArrayList<>();
        int columns = 0;
        for (Node section = tableBlock.getFirstChild(); section != null; section = section.getNext()) {
            for (Node row = section.getFirstChild(); row != null; row = row.getNext()) {
                if (row instanceof TableRow tableRow) {
                    rows.add(tableRow);
                    int cells = 0;
                    for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext()) {
                        cells++;
                    }
                    columns = Math.max(columns, cells);
                }
            }
        }
        if (rows.isEmpty() || columns == 0) {
            return;
        }
        int[] widths = columnWidths(rows, columns);
        XWPFTable table;
        if (cellTarget == null) {
            if (pageBreakPending) {
                // 表の段落の改ページ指定は効かないため、改ページ用の小さな段落を前に置く
                XWPFParagraph spacer = newBlock(StyleResolver.NORMAL);
                spacer.setSpacingBefore(0);
                spacer.setSpacingAfter(0);
                spacer.setSpacingBetween(4, LineSpacingRule.EXACT);
            }
            table = document.createTable(rows.size(), columns);
        } else {
            // HTML の表のセルの中の Markdown の表は、入れ子の表にする
            table = new XWPFTable(cellTarget.getCTTc().addNewTbl(), cellTarget, rows.size(), columns);
            cellTarget.insertTable(cellTarget.getTables().size(), table);
            cellFirstParagraphFree = false;
        }
        CTTblPr tblPr = table.getCTTbl().getTblPr() != null ? table.getCTTbl().getTblPr()
                : table.getCTTbl().addNewTblPr();
        if (tblPr.isSetTblBorders()) {
            // 罫線は表スタイルに任せる
            tblPr.unsetTblBorders();
        }
        table.setStyleID(styles.resolve(StyleResolver.TABLE_GRID));
        table.setWidth("100%");
        var look = tblPr.isSetTblLook() ? tblPr.getTblLook() : tblPr.addNewTblLook();
        look.setFirstRow(true);
        look.setLastRow(false);
        look.setFirstColumn(false);
        look.setLastColumn(false);
        look.setNoHBand(true);
        look.setNoVBand(true);
        CTTblGrid grid = table.getCTTbl().getTblGrid() != null ? table.getCTTbl().getTblGrid()
                : table.getCTTbl().addNewTblGrid();
        while (grid.sizeOfGridColArray() > 0) {
            grid.removeGridCol(0);
        }
        for (int width : widths) {
            grid.addNewGridCol().setW(BigInteger.valueOf(width));
        }

        Supplier<XWPFParagraph> savedParagraphs = paragraphs;
        Deque<BigInteger> savedLists = new ArrayDeque<>(lists);
        int savedQuote = quoteDepth;
        String savedAlert = alertStyle;
        lists.clear();
        quoteDepth = 0;
        alertStyle = null;
        try {
            for (int r = 0; r < rows.size(); r++) {
                TableRow row = rows.get(r);
                XWPFTableRow tableRow = table.getRow(r);
                boolean header = row.getParent() instanceof TableHead;
                if (header) {
                    tableRow.setRepeatHeader(true);
                }
                int c = 0;
                for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext(), c++) {
                    XWPFTableCell tableCell = tableRow.getCell(c);
                    tableCell.setWidth(String.valueOf(widths[c]));
                    renderCell(tableCell, (TableCell) cell, header);
                }
                for (; c < columns; c++) {
                    XWPFTableCell tableCell = tableRow.getCell(c);
                    tableCell.setWidth(String.valueOf(widths[c]));
                    tableCell.getParagraphs().get(0).setStyle(styles.resolve(StyleResolver.TABLE_TEXT));
                }
            }
        } finally {
            paragraphs = savedParagraphs;
            lists.addAll(savedLists);
            quoteDepth = savedQuote;
            alertStyle = savedAlert;
        }
    }

    /**
     * 列幅（twip）: 各列の最も長いセルの文字数（全角は 2）に比例させ、極端に狭く・広くならないよう制限する。
     */
    private int[] columnWidths(List<TableRow> rows, int columns) {
        double[] weight = new double[columns];
        for (TableRow row : rows) {
            int c = 0;
            for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext(), c++) {
                weight[c] = Math.max(weight[c], displayWidth(HeadingAnchors.textOf(cell)));
            }
        }
        double total = 0;
        for (int c = 0; c < columns; c++) {
            weight[c] = Math.max(4, Math.min(60, weight[c])) + 2;
            total += weight[c];
        }
        int[] widths = new int[columns];
        int available = cellWidth > 0 ? availableWidth() : page.textWidth();
        for (int c = 0; c < columns; c++) {
            widths[c] = (int) Math.round(available * weight[c] / total);
        }
        return widths;
    }

    private static int displayWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            width += isWide(cp) ? 2 : 1;
            i += Character.charCount(cp);
        }
        return width;
    }

    private void renderCell(XWPFTableCell cell, TableCell node, boolean header) {
        cell.setVerticalAlignment(XWPFTableCell.XWPFVertAlign.CENTER);
        XWPFParagraph p = cell.getParagraphs().get(0);
        p.setStyle(styles.resolve(StyleResolver.TABLE_TEXT));
        if (node.getAlignment() != null) {
            p.setAlignment(switch (node.getAlignment()) {
                case CENTER -> ParagraphAlignment.CENTER;
                case RIGHT -> ParagraphAlignment.RIGHT;
                default -> ParagraphAlignment.LEFT;
            });
        }
        if (header) {
            format.bold++;
        }
        inline(p, node);
        if (header) {
            format.bold--;
        }
    }

    // ---- 脚注 ----

    private void renderFootnoteReference(FootnoteReference reference) {
        FootnoteDefinition definition = footnoteDefinitions.get(reference.getLabel().toLowerCase(Locale.ROOT));
        if (definition == null || inFootnote) {
            XWPFRun run = newRun();
            if (run != null) {
                run.setText("[" + reference.getLabel() + "]");
            }
            if (definition == null) {
                warnings.add("Footnote definition not found: [^" + reference.getLabel() + "]");
            }
            return;
        }
        XWPFFootnote footnote = createFootnote();

        // 脚注の本文を出力する（本文の段落・書式の文脈を退避する）
        XWPFParagraph savedParagraph = paragraph;
        CTHyperlink savedHyperlink = hyperlink;
        boolean savedHtmlHyperlink = htmlHyperlink;
        InlineFormat savedFormat = format;
        Supplier<XWPFParagraph> savedParagraphs = paragraphs;
        Deque<BigInteger> savedLists = new ArrayDeque<>(lists);
        int savedQuote = quoteDepth;
        String savedAlert = alertStyle;
        boolean savedPendingNumber = pendingItemNumber;
        String savedTask = pendingTaskPrefix;
        paragraph = null;
        hyperlink = null;
        htmlHyperlink = false;
        format = new InlineFormat();
        paragraphs = footnote::createParagraph;
        lists.clear();
        quoteDepth = 0;
        alertStyle = null;
        pendingItemNumber = false;
        pendingTaskPrefix = null;
        inFootnote = true;
        try {
            visitChildren(definition);
            if (footnote.getParagraphs().isEmpty()) {
                newBlock(StyleResolver.NORMAL);
            }
            XWPFParagraph first = footnote.getParagraphs().get(0);
            boolean hasMark = !first.getRuns().isEmpty()
                    && first.getRuns().get(0).getCTR().sizeOfFootnoteRefArray() > 0;
            if (hasMark) {
                // POI が最初の段落に脚注番号を入れている
                first.getRuns().get(0).setStyle(styles.resolve(StyleResolver.FOOTNOTE_REFERENCE));
                first.insertNewRun(1).setText(" ");
            } else {
                first.insertNewRun(0).setText(" ");
                XWPFRun mark = first.insertNewRun(0);
                mark.setStyle(styles.resolve(StyleResolver.FOOTNOTE_REFERENCE));
                mark.getCTR().addNewFootnoteRef();
            }
        } finally {
            inFootnote = false;
            paragraph = savedParagraph;
            hyperlink = savedHyperlink;
            htmlHyperlink = savedHtmlHyperlink;
            format = savedFormat;
            paragraphs = savedParagraphs;
            lists.clear();
            lists.addAll(savedLists);
            quoteDepth = savedQuote;
            alertStyle = savedAlert;
            pendingItemNumber = savedPendingNumber;
            pendingTaskPrefix = savedTask;
        }

        XWPFRun ref = newRun();
        if (ref != null) {
            ref.setStyle(styles.resolve(StyleResolver.FOOTNOTE_REFERENCE));
            ref.getCTR().addNewFootnoteReference().setId(footnote.getId());
        }
    }

    /**
     * 脚注を作る。脚注パートがなければ、区切り線（id -1, 0）とともに作る。
     */
    private XWPFFootnote createFootnote() {
        XWPFFootnotes footnotes = footnotesPart();
        if (footnotes == null) {
            footnotes = document.createFootnotes();
            addSeparator(footnotes, -1, STFtnEdn.SEPARATOR, true);
            addSeparator(footnotes, 0, STFtnEdn.CONTINUATION_SEPARATOR, false);
        }
        long max = 0;
        for (XWPFFootnote note : footnotes.getFootnotesList()) {
            if (note.getId() != null) {
                max = Math.max(max, note.getId().longValue());
            }
        }
        CTFtnEdn ct = CTFtnEdn.Factory.newInstance();
        ct.setId(BigInteger.valueOf(max + 1));
        ct.setType(STFtnEdn.NORMAL);
        return footnotes.addFootnote(ct);
    }

    private XWPFFootnotes footnotesPart() {
        for (var part : document.getRelations()) {
            if (part instanceof XWPFFootnotes footnotes) {
                return footnotes;
            }
        }
        return null;
    }

    private static void addSeparator(XWPFFootnotes footnotes, long id, STFtnEdn.Enum type, boolean separator) {
        CTFtnEdn ct = CTFtnEdn.Factory.newInstance();
        ct.setId(BigInteger.valueOf(id));
        ct.setType(type);
        var p = ct.addNewP();
        p.addNewPPr().addNewSpacing().setAfter(BigInteger.ZERO);
        var r = p.addNewR();
        if (separator) {
            r.addNewSeparator();
        } else {
            r.addNewContinuationSeparator();
        }
        footnotes.addFootnote(ct);
    }

    // ======================================================================
    // インライン
    // ======================================================================

    private void inline(XWPFParagraph target, Node node) {
        XWPFParagraph saved = paragraph;
        InlineFormat savedFormat = format.copy();
        paragraph = target;
        visitChildren(node);
        if (htmlHyperlink) {
            // 閉じられていない <a>
            hyperlink = null;
            htmlHyperlink = false;
        }
        paragraph = saved;
        format = savedFormat;
    }

    @Override
    public void visit(Text text) {
        addText(text.getLiteral());
    }

    void addText(String text) {
        XWPFRun run = newRun();
        if (run != null) {
            run.setText(text);
        }
    }

    @Override
    public void visit(SoftLineBreak softLineBreak) {
        // 日本語などの文字同士の改行は空白にしない（ブラウザの多くは空白として表示するが、Word では不自然になる）
        if (isWide(lastChar(softLineBreak.getPrevious())) && isWide(firstChar(softLineBreak.getNext()))) {
            return;
        }
        addText(" ");
    }

    @Override
    public void visit(HardLineBreak hardLineBreak) {
        addBreak();
    }

    void addBreak() {
        XWPFRun run = newRun();
        if (run != null) {
            run.addBreak();
        }
    }

    @Override
    public void visit(HtmlInline htmlInline) {
        String literal = htmlInline.getLiteral();
        if (BR.matcher(literal).matches()) {
            addBreak();
            return;
        }
        Matcher m = TAG.matcher(literal);
        if (!m.matches()) {
            return;
        }
        boolean closing = !m.group(1).isEmpty();
        String name = m.group(2).toLowerCase(Locale.ROOT);
        Map<String, String> attributes = InlineFormat.attributes(m.group(3));
        if (format.applyTag(name, !closing)) {
            return;
        }
        switch (name) {
            case "a" -> {
                if (closing) {
                    if (htmlHyperlink) {
                        hyperlink = null;
                        htmlHyperlink = false;
                    }
                } else if (hyperlink == null && paragraph != null && attributes.containsKey("href")) {
                    hyperlink = createHyperlink(attributes.get("href"));
                    htmlHyperlink = hyperlink != null;
                }
            }
            case "img" -> addImage(attributes.get("src"), attributes.getOrDefault("alt", ""),
                    attributes.get("width"), attributes.get("height"));
            default -> {
                // その他のタグは出力しない（タグの間のテキストは通常どおり出力される）
            }
        }
    }

    @Override
    public void visit(Emphasis emphasis) {
        format.italic++;
        visitChildren(emphasis);
        format.italic--;
    }

    @Override
    public void visit(StrongEmphasis strongEmphasis) {
        format.bold++;
        visitChildren(strongEmphasis);
        format.bold--;
    }

    @Override
    public void visit(CustomNode customNode) {
        if (customNode instanceof Strikethrough) {
            format.strike++;
            visitChildren(customNode);
            format.strike--;
        } else if (customNode instanceof FootnoteReference reference) {
            renderFootnoteReference(reference);
        } else {
            visitChildren(customNode);
        }
    }

    @Override
    public void visit(Code code) {
        format.code++;
        addText(code.getLiteral());
        format.code--;
    }

    @Override
    public void visit(Link link) {
        if (paragraph == null || hyperlink != null) {
            visitChildren(link);
            return;
        }
        CTHyperlink created = createHyperlink(link.getDestination());
        if (created == null) {
            visitChildren(link);
            return;
        }
        hyperlink = created;
        try {
            visitChildren(link);
        } finally {
            hyperlink = null;
        }
    }

    /** 現在の段落にリンクを作る。作れなければ {@code null}（リンクなしの文字として出力する）。 */
    CTHyperlink createHyperlink(String destination) {
        if (destination == null || destination.isEmpty() || paragraph == null) {
            return null;
        }
        if (destination.startsWith("#")) {
            String bookmark = anchors.bookmarkForAnchor(destination.substring(1));
            if (bookmark == null) {
                warnings.add("Link target not found in the document: " + destination);
                return null;
            }
            CTHyperlink h = paragraph.getCTP().addNewHyperlink();
            h.setAnchor(bookmark);
            h.setHistory(true);
            return h;
        }
        String target = destination;
        String anchor = null;
        if (options.markdownLinksToDocx()) {
            Matcher m = MARKDOWN_LINK.matcher(destination);
            if (m.matches() && !destination.startsWith("/")) {
                target = m.group(1) + ".docx";
                if (m.group(3) != null && m.group(3).length() > 1) {
                    anchor = HeadingAnchors.bookmarkForSlug(m.group(3).substring(1));
                }
            }
        }
        try {
            String id = paragraph.getPart().getPackagePart()
                    .addExternalRelationship(target, XWPFRelation.HYPERLINK.getRelation()).getId();
            CTHyperlink h = paragraph.getCTP().addNewHyperlink();
            h.setId(id);
            if (anchor != null) {
                h.setAnchor(anchor);
            }
            h.setHistory(true);
            return h;
        } catch (IllegalArgumentException e) {
            warnings.add("Invalid link: " + destination);
            return null;
        }
    }

    /** 現在のリンクを終える（HTML ブロックの {@code </a>} 用）。 */
    void endHyperlink() {
        hyperlink = null;
    }

    boolean inHyperlink() {
        return hyperlink != null;
    }

    void setHyperlink(CTHyperlink link) {
        hyperlink = link;
    }

    @Override
    public void visit(Image image) {
        addImage(image.getDestination(), HeadingAnchors.textOf(image), null, null);
    }

    /**
     * 画像を現在の段落に追加する。読み込めなければ代替テキストを出力し警告する。
     *
     * @param widthAttr  HTML の width 属性（ピクセル）。{@code null} なら画像の大きさ
     * @param heightAttr HTML の height 属性（ピクセル）
     */
    void addImage(String destination, String alt, String widthAttr, String heightAttr) {
        XWPFRun run = newRun();
        if (run == null) {
            return;
        }
        String fallback = alt == null || alt.isEmpty() ? "[image]" : alt;
        if (inFootnote) {
            warnings.add("Images in footnotes are not supported: " + destination);
            run.setText(fallback);
            return;
        }
        try {
            ImageLoader.LoadedImage loaded = ImageLoader.load(destination, baseDirectory);
            int width = loaded.widthPx();
            int height = loaded.heightPx();
            Integer w = pixels(widthAttr);
            Integer h = pixels(heightAttr);
            if (w != null && h != null) {
                width = w;
                height = h;
            } else if (w != null) {
                height = (int) Math.round((double) loaded.heightPx() * w / loaded.widthPx());
                width = w;
            } else if (h != null) {
                width = (int) Math.round((double) loaded.widthPx() * h / loaded.heightPx());
                height = h;
            }
            addPicture(run, loaded.data(), loaded.pictureType(), loaded.fileName(),
                    Math.max(1, width), Math.max(1, height), alt);
        } catch (ImageLoader.ImageException e) {
            warnings.add(e.getMessage());
            run.setText(fallback);
        } catch (IOException | InvalidFormatException e) {
            warnings.add("Failed to embed image " + destination + ": " + e.getMessage());
            run.setText(fallback);
        }
    }

    private static Integer pixels(String value) {
        if (value == null) {
            return null;
        }
        Matcher m = Pattern.compile("^\\s*(\\d+(?:\\.\\d+)?)\\s*(px)?\\s*$").matcher(value);
        return m.matches() ? (int) Math.round(Double.parseDouble(m.group(1))) : null;
    }

    /**
     * 画像を埋め込む。96 dpi とみなし、本文領域（字下げを除く）に収まるよう縮小する。
     */
    private XWPFPicture addPicture(XWPFRun run, byte[] data, int type, String fileName, int widthPx, int heightPx,
                                   String description) throws IOException, InvalidFormatException {
        double widthPt = Units.pixelToPoints(widthPx);
        double heightPt = Units.pixelToPoints(heightPx);
        double indentPt = (lists.size() * ListNumbering.LEVEL_INDENT + quoteDepth * QUOTE_INDENT) / 20.0;
        // 表のセルの中では、セルの幅（左右の余白を除く）に収める
        double areaPt = cellWidth > 0 ? (cellWidth - 2 * HtmlTableRenderer.CELL_MARGIN) / 20.0 : page.textWidth() / 20.0;
        double maxWidth = Math.max(36, areaPt - indentPt);
        double maxHeight = page.textHeight() / 20.0 * 0.9;
        double scale = Math.min(1.0, Math.min(maxWidth / widthPt, maxHeight / heightPt));
        XWPFPicture picture = run.addPicture(new ByteArrayInputStream(data), type, fileName,
                Units.toEMU(widthPt * scale), Units.toEMU(heightPt * scale));
        if (description != null && !description.isBlank()) {
            CTDrawing drawing = run.getCTR().getDrawingArray(run.getCTR().sizeOfDrawingArray() - 1);
            if (drawing.sizeOfInlineArray() > 0) {
                CTInline inline = drawing.getInlineArray(0);
                inline.getDocPr().setDescr(description);
            }
        }
        return picture;
    }

    XWPFRun newRun() {
        if (paragraph == null) {
            return null;
        }
        XWPFRun run;
        if (hyperlink != null) {
            run = new XWPFHyperlinkRun(hyperlink, hyperlink.addNewR(), paragraph);
            run.setStyle(styles.resolve(StyleResolver.HYPERLINK));
        } else {
            run = paragraph.createRun();
        }
        if (format.code > 0) {
            run.setStyle(styles.resolve(StyleResolver.VERBATIM_CHAR));
        } else if (format.keyboard > 0) {
            run.setStyle(styles.resolve(StyleResolver.KEYBOARD_CHAR));
        }
        format.applyTo(run);
        return run;
    }

    // ---- HtmlBlockRenderer から使う ----

    StyleResolver styles() {
        return styles;
    }

    boolean inFootnote() {
        return inFootnote;
    }

    /** 表を置ける幅（twip）。セルの中ならセルの幅から余白を除いたもの。 */
    int availableWidth() {
        if (cellWidth > 0) {
            return Math.max(720, cellWidth - 2 * HtmlTableRenderer.CELL_MARGIN);
        }
        return Math.max(720, page.textWidth() - lists.size() * ListNumbering.LEVEL_INDENT - quoteDepth * QUOTE_INDENT);
    }

    /**
     * 表を作る（1 行 1 列）。本文なら改ページの指定を処理し、セルの中なら入れ子の表にする。
     *
     * @param cell 入れ子にする場合のセル（本文なら {@code null}）
     */
    XWPFTable newTable(XWPFTableCell cell) {
        if (cell == null) {
            if (pageBreakPending) {
                // 表の段落の改ページ指定は効かないため、改ページ用の小さな段落を前に置く
                XWPFParagraph spacer = newBlock(StyleResolver.NORMAL);
                spacer.setSpacingBefore(0);
                spacer.setSpacingAfter(0);
                spacer.setSpacingBetween(4, LineSpacingRule.EXACT);
            }
            return document.createTable();
        }
        XWPFTable table = new XWPFTable(cell.getCTTc().addNewTbl(), cell);
        cell.insertTable(cell.getTables().size(), table);
        // セルの最初の（空の）段落は表より前にあるため、以降の段落は表の後に作る
        cellFirstParagraphFree = false;
        return table;
    }

    /** セルの中の出力の前の状態（{@link #exitCell} で戻す）。 */
    record CellState(Supplier<XWPFParagraph> paragraphs, Deque<BigInteger> lists, int quoteDepth, String alertStyle,
                     int cellWidth, XWPFTableCell cellTarget, boolean cellFirstParagraphFree,
                     XWPFParagraph paragraph) {
    }

    /**
     * 以降の段落をセルの中に作る。セルの最初の段落（空）は、最初のブロックに使う。リスト・引用の文脈は持ち込まない。
     *
     * @param width セルの幅（twip）
     */
    CellState enterCell(XWPFTableCell cell, int width) {
        CellState saved = new CellState(paragraphs, new ArrayDeque<>(lists), quoteDepth, alertStyle, cellWidth,
                cellTarget, cellFirstParagraphFree, paragraph);
        cellFirstParagraphFree = true;
        paragraphs = () -> {
            if (cellFirstParagraphFree) {
                cellFirstParagraphFree = false;
                return cell.getParagraphs().get(0);
            }
            return cell.addParagraph();
        };
        lists.clear();
        quoteDepth = 0;
        alertStyle = null;
        cellWidth = width;
        cellTarget = cell;
        paragraph = null;
        return saved;
    }

    void exitCell(CellState saved) {
        paragraphs = saved.paragraphs();
        lists.clear();
        lists.addAll(saved.lists());
        quoteDepth = saved.quoteDepth();
        alertStyle = saved.alertStyle();
        cellWidth = saved.cellWidth();
        cellTarget = saved.cellTarget();
        cellFirstParagraphFree = saved.cellFirstParagraphFree();
        paragraph = saved.paragraph();
    }

    XWPFParagraph currentParagraph() {
        return paragraph;
    }

    void setCurrentParagraph(XWPFParagraph p) {
        paragraph = p;
    }

    InlineFormat format() {
        return format;
    }

    void warn(String message) {
        warnings.add(message);
    }

    // ======================================================================
    // 補助
    // ======================================================================

    private static int lastChar(Node node) {
        for (Node n = node; n != null; n = n.getLastChild()) {
            if (n instanceof Text text && !text.getLiteral().isEmpty()) {
                return text.getLiteral().codePointBefore(text.getLiteral().length());
            }
            if (n instanceof Code code && !code.getLiteral().isEmpty()) {
                return -1;
            }
        }
        return -1;
    }

    private static int firstChar(Node node) {
        for (Node n = node; n != null; n = n.getFirstChild()) {
            if (n instanceof Text text && !text.getLiteral().isEmpty()) {
                return text.getLiteral().codePointAt(0);
            }
            if (n instanceof Code) {
                return -1;
            }
        }
        return -1;
    }

    /** 全角の文字（漢字・かな・全角記号など）か。 */
    static boolean isWide(int codePoint) {
        if (codePoint < 0x1100) {
            return false;
        }
        Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
        if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL
                || script == Character.UnicodeScript.BOPOMOFO) {
            return true;
        }
        Character.UnicodeBlock block = Character.UnicodeBlock.of(codePoint);
        return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_FORMS
                || block == Character.UnicodeBlock.VERTICAL_FORMS;
    }

    private static String stripTrailingNewline(String s) {
        return s.endsWith("\n") ? s.substring(0, s.length() - 1) : s;
    }
}
