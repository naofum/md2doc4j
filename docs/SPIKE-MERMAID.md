# フェーズ0 検証結果: Mermaid の Java 内描画

実施日: 2026-12-12 / 環境: Windows 11, Amazon Corretto 21.0.11（GraalVM ではない通常の JDK）

## 結論

**Java 内（Node.js・ブラウザ・外部サーバーなし）で Mermaid を描画できる。方式を採用する。**

主要7種類（flowchart / sequence / class / state / er / gantt / pie）を SVG 化・PNG 化でき、日本語も表示される。
CLI でサンプル Markdown を変換し、Mermaid 図が PNG として docx に埋め込まれることを確認した。

## 方式

```
Mermaid ソース
  │  GraalJS 25.0 (js-community) 上で実行
  │    mermaid-bundle.js = mermaid 12.4.1 + linkedom（DOM） + md2doc4j の代替 API（esbuild で IIFE 化）
  │      ・getBBox / getComputedTextLength / getTotalLength など → geometry.mjs / path.mjs
  │      ・文字幅 → Java の AWT FontMetrics（TextMeasurer）をコールバックで呼ぶ
  │      ・<style> のルールの適用（text-anchor, font-*）→ cascade.mjs（linkedom の matches を使用）
  │      ・CSSStyleSheet / setTimeout / atob / structuredClone の代替
  ▼
SVG（SVG 2 / CSS3 を含む）
  │  SvgFixup: Batik（SVG 1.1 / CSS2）向けに補正
  │    feDropShadow → SVG 1.1 フィルター、CSS3 セレクター・値の除去、rgba/hsl → #rrggbb、
  │    rect の width/height 省略の補完、orient="auto-start-reverse" → auto
  ▼
Batik 1.20 で PNG 化（2倍解像度）
```

## 計測結果

| 項目 | 時間 |
|---|---|
| mermaid バンドルの読み込み（初回 Context 作成） | 約 5〜14 秒（ばらつき大） |
| 図1つの SVG 化（2回目以降） | 0.1〜2.2 秒（flowchart / class が遅い） |
| PNG 化 | 0.05〜1 秒 |
| CLI でサンプル（図1つ）を変換（JVM 起動込み） | 約 9 秒 |

通常の JDK では Truffle の最適化コンパイラが働かず、インタプリタ実行になるため遅い。

## ライセンス

| 対象 | ライセンス | 判定 |
|---|---|---|
| GraalJS 25.0.5.1（polyglot, js-language, truffle-*, regex, xz） | UPL-1.0 / MIT | 可 |
| org.graalvm.shadowed:icu4j | Unicode/ICU License | 可 |
| バンドルした npm パッケージ 71 個 | MIT / ISC / BSD / Apache-2.0 / (MPL-2.0 OR Apache-2.0) | 可（`THIRD-PARTY-NOTICES.txt` に集約） |
| elkjs（mermaid 12 の既定レイアウト） | EPL-2.0 | **同梱しない**。dagre（MIT）レイアウトを使う |

`js-bundle/licenses.mjs` がバンドル時に許可リスト外のライセンスを検出するとエラーにする。

## 判明した課題（フェーズ3で対応）

フェーズ3で対応した内容と、全 23 種類の図の確認結果は [TODO.md](TODO.md) のフェーズ3を参照。

1. **速度**: ✅ 対応済み（[PERFORMANCE.md](PERFORMANCE.md)）。読み込み約 4.2 秒、CLI で図 1 つの文書が約 4 秒、キャッシュ済みなら約 1.2 秒。
2. **始点側の矢印**: ✅ 始点用に反転したマーカーを生成。
3. **透明度**: ✅ `fill-opacity` / `stroke-opacity` に変換。
4. **HTML ラベル**: `htmlLabels: false` のまま。`<switch>` 内の foreignObject は除去して text を使う。
5. **フォント**: ✅ `diagram.fontFamily` / `fontSize` で指定可能。Linux での確認は未実施。
6. **未確認の図**: ✅ 23 種類で確認（`MoreDiagramsTest`）。
7. **テストの assert**: 変更なし。
8. **Java 17 環境**: ✅ GraalJS 描画は読み込まれず、警告してコードとして出力することを確認。

（フェーズ0時点の記述）

2. **始点側の矢印**: `orient="auto-start-reverse"` を `auto` に置き換えているため、双方向矢印などの始点側の向きが逆になる可能性がある。反転したマーカーを生成して対応する。
3. **透明度**: `rgba()` の透明度が失われる。`fill-opacity` / `stroke-opacity` への変換を検討する。
4. **HTML ラベル**: Batik は foreignObject を描画できないため `htmlLabels: false` にしている。ラベル内の Markdown 書式（太字など）の再現度を確認する。
5. **フォント**: 計測と描画は `sans-serif`（Java の論理フォント）。Linux などでは日本語フォントの導入が必要。フォント指定の設定項目を用意する。
6. **未確認の図**: mindmap, gitGraph, journey, timeline, quadrant, sankey, xychart, block, architecture, c4 など。
7. **テストの assert**: Truffle 内部の assert が失敗するため、テスト時は `-da:com.oracle... -da:org.graalvm...` を指定している（実行時は通常 assert 無効なので影響なし）。
8. **Java 17 環境**: CLI の実行 jar を Java 17 で実行した場合に GraalJS 描画が無視され、他の描画エンジンに切り替わることを確認する。
