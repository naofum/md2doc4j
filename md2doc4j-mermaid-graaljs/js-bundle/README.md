# mermaid バンドルの生成

GraalJS 上で実行する mermaid のバンドルを `../src/main/resources/io/github/naofum/md2doc4j/mermaid/graaljs/` に生成する。
生成物はリポジトリにコミットするため、Maven のビルドに Node.js は不要。mermaid を更新するときのみ実行する。

```
npm install
npm run bundle      # 生成とライセンス検査
node vm-test.mjs    # Node.js の vm（Node 固有のグローバルなし）で動作確認。SVG は out/ に出力
```

Windows の PowerShell では `npm.cmd` を使う。

## 生成物

| パス（resources 配下） | 内容 |
|---|---|
| `mermaid/shim.js` | DOM の代替（linkedom など）。最初にスクリプトとして実行する |
| `mermaid/mermaid-bundle.mjs` | mermaid 本体（ES モジュール、起動時に読む部分） |
| `mermaid/chunks/*.mjs` | 図の種類ごとのコード。`import()` で必要なときに読む |
| `THIRD-PARTY-NOTICES.txt` | 同梱パッケージのライセンス |
| （`out/mermaid-bundle.js`） | 単一ファイル版。vm-test.mjs / bench.mjs 用（コミットしない） |

## ソース

| ファイル | 内容 |
|---|---|
| `entry.mjs` | Java から呼ぶ `md2doc4jRender(code, optionsJson)` |
| `entry-iife.mjs` | 単一ファイル版の入口（shim + entry） |
| `shim.mjs` | linkedom による DOM と、ブラウザ API の代替の組み込み |
| `polyfills.mjs` | 読み込み時に必要な API（atob / btoa / structuredClone） |
| `geometry.mjs` / `path.mjs` | getBBox / getComputedTextLength / getTotalLength / getPointAtLength |
| `cascade.mjs` | `<style>` のルールから text-anchor・font-* の値を求める（セレクターの自前照合） |
| `css.mjs` | CSSStyleSheet の代替 |
| `cssom-stub.mjs` | linkedom の `style.sheet` 用（cssomnom の代わり） |
| `canvas-stub.mjs` | linkedom の canvas 用（何も描かない 2D コンテキスト。cytoscape を使う architecture 図など） |
| `timers.mjs` | setTimeout など（Java 側から順に実行） |
| `patches.mjs` | mermaid のソースへの、動作を変えない高速化パッチ |
| `licenses.mjs` | 同梱パッケージのライセンスの集約・検査 |

elkjs（EPL-2.0）はスタブに置き換えて同梱しない（docs/DECISIONS.md D-012）。

## 速度の計測・分析

```
MD2DOC4J_NO_MINIFY=1 node bundle.mjs              # out/mermaid-bundle.debug.js（非圧縮）を生成
node --cpu-prof --cpu-prof-dir=out/prof bench.mjs 20
node prof-report.mjs out/prof/<file>.cpuprofile    # 関数ごとの時間
node prof-callers.mjs out/prof/<file>.cpuprofile <行番号>   # 呼び出し元
```

GraalJS での計測は docs/PERFORMANCE.md を参照。
