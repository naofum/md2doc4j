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

import org.commonmark.ext.footnotes.FootnoteDefinition;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.Heading;
import org.commonmark.node.Node;
import org.commonmark.node.Text;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 見出しのアンカー（GitHub と同じ規則の ID）と、Word のブックマーク名の対応。
 *
 * <p>GitHub の規則: 小文字にし、英数字・空白・ハイフン・アンダースコア以外を除き、空白をハイフンにする。
 * 同じ ID が続く場合は {@code -1}, {@code -2} を付ける。</p>
 * <p>Word のブックマーク名は英数字とアンダースコアのみ・40 文字以内・先頭は文字のため、{@code _md} で始まる名前に変換する
 * （アンダースコアで始まるブックマークは Word で非表示になる）。</p>
 */
final class HeadingAnchors {

    private static final Pattern REMOVE = Pattern.compile("[^\\p{L}\\p{N}\\p{M}\\s_-]");
    private static final int MAX_BOOKMARK = 40;

    /** 見出しノード → ブックマーク名 */
    private final Map<Heading, String> bookmarks = new HashMap<>();
    /** GitHub 形式のアンカー ID → ブックマーク名 */
    private final Map<String, String> anchors = new LinkedHashMap<>();
    /** 本文の見出し（文書の順。脚注の中の見出しは除く） */
    private final List<Heading> headings = new ArrayList<>();

    static HeadingAnchors collect(Node document) {
        HeadingAnchors result = new HeadingAnchors();
        Map<String, Integer> slugCounts = new HashMap<>();
        Map<String, Integer> bookmarkCounts = new HashMap<>();
        document.accept(new AbstractVisitor() {
            @Override
            public void visit(Heading heading) {
                String base = slug(textOf(heading));
                int n = slugCounts.merge(base, 1, Integer::sum) - 1;
                String slug = n == 0 ? base : base + "-" + n;
                String bookmark = bookmarkName(slug, bookmarkCounts);
                result.bookmarks.put(heading, bookmark);
                result.anchors.put(slug, bookmark);
                if (!inFootnote(heading)) {
                    result.headings.add(heading);
                }
            }
        });
        return result;
    }

    private static boolean inFootnote(Node node) {
        for (Node n = node.getParent(); n != null; n = n.getParent()) {
            if (n instanceof FootnoteDefinition) {
                return true;
            }
        }
        return false;
    }

    /** 本文の見出し（目次の項目）。 */
    List<Heading> headings() {
        return headings;
    }

    String bookmarkFor(Heading heading) {
        return bookmarks.get(heading);
    }

    /**
     * リンク先（{@code #...} の {@code #} より後）に対応するブックマーク名。見つからなければ {@code null}。
     */
    String bookmarkForAnchor(String fragment) {
        String decoded;
        try {
            decoded = URLDecoder.decode(fragment.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            decoded = fragment;
        }
        String bookmark = anchors.get(decoded);
        if (bookmark == null) {
            bookmark = anchors.get(decoded.toLowerCase(Locale.ROOT));
        }
        return bookmark;
    }

    static String slug(String text) {
        String lower = text.toLowerCase(Locale.ROOT).strip();
        return REMOVE.matcher(lower).replaceAll("").replaceAll("\\s", "-");
    }

    /**
     * 別の文書の見出しアンカー（{@code other.md#slug}）に対応するブックマーク名。同名の見出しの番号付けは考慮しない。
     */
    static String bookmarkForSlug(String fragment) {
        String decoded;
        try {
            decoded = URLDecoder.decode(fragment.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            decoded = fragment;
        }
        return bookmarkName(decoded.toLowerCase(Locale.ROOT), new HashMap<>());
    }

    private static String bookmarkName(String slug, Map<String, Integer> counts) {
        String body = slug.replaceAll("[^\\p{L}\\p{N}_]", "_");
        String base = "_md" + (body.isEmpty() ? "" : "_" + body);
        if (base.length() > MAX_BOOKMARK - 4) {
            base = base.substring(0, MAX_BOOKMARK - 4);
        }
        int n = counts.merge(base, 1, Integer::sum) - 1;
        return n == 0 ? base : base + "_" + n;
    }

    static String textOf(Node node) {
        StringBuilder sb = new StringBuilder();
        node.accept(new AbstractVisitor() {
            @Override
            public void visit(Text text) {
                sb.append(text.getLiteral());
            }

            @Override
            public void visit(Code code) {
                sb.append(code.getLiteral());
            }
        });
        return sb.toString();
    }
}
