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
package io.github.naofum.md2doc4j.spi;

/**
 * コードブロック（例: {@code ```mermaid}）を画像に描画する SPI。
 *
 * <p>実装は {@code META-INF/services/io.github.naofum.md2doc4j.spi.DiagramRenderer} に登録し、
 * {@link java.util.ServiceLoader} で検出される。</p>
 */
public interface DiagramRenderer {

    /**
     * 描画エンジンの名前（例: {@code graaljs}, {@code mmdc}）。CLI などでの明示指定に使う。
     */
    String name();

    /**
     * 指定した言語（コードブロックの info string）を描画できるか。
     */
    boolean supports(String language);

    /**
     * 実行環境で利用可能か（外部コマンドの有無など）。
     */
    boolean isAvailable();

    /**
     * 自動選択時の優先度。大きいほど優先される。
     */
    default int priority() {
        return 0;
    }

    /**
     * 描画結果のキャッシュを区別するためのキー。描画エンジンや同梱ライブラリのバージョン、描画設定が変わったら変える。
     * {@code null} を返すとキャッシュしない。
     */
    default String cacheKey() {
        return null;
    }

    /**
     * 描画の準備（エンジンの読み込みなど）をバックグラウンドで始める。描画が必要になりそうな時点で呼ばれる。
     * 何度呼ばれてもよい。
     */
    default void prepare() {
    }

    RenderedDiagram render(DiagramRequest request) throws DiagramRenderException;
}
