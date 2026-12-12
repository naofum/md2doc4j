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

import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * {@link DocxRenderer} の動作の設定（公開 API の {@code Md2DocxConfig} から作る）。
 *
 * @param styleOverrides         内蔵 styleId → 文書の Word スタイル（styleId または表示名）
 * @param alertLabels            Alerts の種類（{@code NOTE} など）→ 見出しの表示
 * @param markdownLinksToDocx    他の .md への相対リンクを .docx へのリンクにする
 * @param embedSvg               図に SVG があれば、PNG に加えて SVG も埋め込む（Word 2016 以降でベクター表示）
 * @param diagramOptions         図の描画の設定（{@code DiagramRequest#options()}）
 * @param toc                    目次の設定
 * @param pageBreakBeforeHeading このレベル以下の見出しの前で改ページする（0 ならしない）
 * @param title                  文書の先頭に表題（Title スタイル）として出力する文字（{@code null} なら出力しない）
 * @param cover                  表紙（{@code null} なら作らない。{@code title} より優先する）
 * @param headingNumbers         見出しの番号の書式（目次の項目に番号を付けるため。空なら番号なし）
 */
public record RenderOptions(Map<String, String> styleOverrides, UnaryOperator<String> alertLabels,
                            boolean markdownLinksToDocx, boolean embedSvg, Map<String, String> diagramOptions,
                            TocOptions toc, int pageBreakBeforeHeading, String title, Cover cover,
                            List<String> headingNumbers) {

    public static RenderOptions defaults() {
        return new RenderOptions(Map.of(), type -> type.charAt(0) + type.substring(1).toLowerCase(), false, true,
                Map.of(), TocOptions.defaults(), 0, null, null, List.of());
    }

    /**
     * 表紙（1 ページ目）。表題・副題・その他の行を中央に並べ、次のページから本文を始める。
     *
     * @param title    表題（{@code null} なら出さない）
     * @param subtitle 副題（{@code null} なら出さない）
     * @param lines    作成者・日付などの行
     */
    public record Cover(String title, String subtitle, List<String> lines) {
    }

    /**
     * 目次（TOC フィールド）の設定。
     *
     * @param title        目次の見出し（空なら見出しを出さない）
     * @param depth        載せる見出しのレベル（1〜6）
     * @param atStart      目次の位置の指定（{@code [TOC]} など）がない文書でも、先頭に目次を入れる
     * @param updateOnOpen Word で開いたときにフィールドを更新する（ページ番号を入れる）
     */
    public record TocOptions(String title, int depth, boolean atStart, boolean updateOnOpen) {

        public static TocOptions defaults() {
            return new TocOptions("Contents", 3, false, true);
        }
    }
}
