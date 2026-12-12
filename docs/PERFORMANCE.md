# Mermaid 描画の速度

計測環境: Windows 11, 20 論理 CPU, Amazon Corretto 21.0.11（通常の JDK。GraalJS はインタプリタで実行される）。
同じマシンでも ±30% 程度ばらつくため、複数回の計測の代表値を示す。

## 結果

| 項目 | 改善前 | 改善後 |
|---|---|---|
| mermaid の読み込み | 約 7 秒（最大 14 秒） | **約 4.2 秒** |
| 7 種類の図の描画（初回） | 11.0 秒 | **約 6.8 秒** |
| 7 種類の図の描画（2回目以降） | 3.7 秒 | **約 1.4〜1.8 秒** |
| CLI: 図 1 つの文書（JVM 起動込み） | 9.3 秒 | **4.0 秒**（同梱の起動スクリプト） |
| CLI: 図 7 種類の文書 | — | **7.0 秒**（起動スクリプト） / 11 秒（`java -jar`） |
| CLI: 変更のない図（`--diagram-cache` 使用時） | — | **1.2 秒** |

7 種類の図: flowchart / sequence / class / state / er / gantt / pie（`MermaidBenchmark`）。

## 実施した改善

| # | 内容 | 効果 |
|---|---|---|
| 1 | `cascade.mjs`: CSS ルールの照合を、linkedom の `matches`（呼び出しごとにセレクターを解析）から、事前に解析したセレクターの自前照合に変更。style 要素の探索を svg 直下に限定しキャッシュ | 描画時間の約 6 割を占めていた処理を解消（2回目以降 3.7 → 1.7 秒） |
| 2 | mermaid の `assignWithDepth`（`getConfig()` のたびに設定全体を深くコピー）を、同じ動作のループ版に差し替え（`patches.mjs`） | 描画時間の約 3 割を占めていた処理を短縮 |
| 3 | mermaid の `__name`（関数ごとに `defineProperty`）を何もしない関数に差し替え（`patches.mjs`） | 読み込み・描画の両方で数 % |
| 4 | ES モジュールのコード分割: 図の種類ごとのコード（合計 3.5 MB）を `import()` で遅延読み込み。起動時に読むのは 656 KB のみ（`ClasspathFileSystem` で jar 内から読み込む） | 読み込み時間の短縮 |
| 5 | DOM の代替（shim）を ES モジュールとは別のスクリプトにして先に実行 | コード分割時の評価順の問題（DOMPurify の初期化失敗）を回避 |
| 6 | linkedom の `style.sheet` 用の cssomnom（194 KB）を軽量な代替に置き換え | shim の読み込み 2.3 → 1.5 秒 |
| 7 | `atob` / `btoa` を Java で実装（HTML 実体参照テーブルの復号に使われる） | 読み込み時間の短縮 |
| 8 | `prepare()`: 文書に描画すべき図があれば、mermaid の読み込みと Batik の初期化を別スレッドで先に開始 | テンプレート読み込み・本文生成と並行化（約 1 秒） |
| 9 | 描画結果のキャッシュ（メモリ: 既定、ディレクトリ: `--diagram-cache` / Maven プラグインは `target/md2doc4j-cache`） | 同じ図は描画しない。全図がキャッシュ済みなら mermaid を読み込まない |
| 10 | CLI の起動スクリプトで `-XX:TieredStopAtLevel=1`（C1 コンパイラのみ） | 短時間で終わる JVM では、C2 のコンパイル負荷がなくなり大幅に速い（7.1 → 4.0 秒） |
| 11 | `handDrawnSeed: 1` で roughjs の乱数を固定 | 出力が毎回同じになり、キャッシュ・テストが安定 |

すべての改善で、7 種類の図の SVG 出力が改善前と同一であることを確認した（gantt は「今日」の線の位置のみ日時に依存）。

## 試したが採用しなかったもの

| 内容 | 結果 |
|---|---|
| GraalVM CE 25（Truffle の最適化コンパイラ有効） | 2回目以降は速い（7 種類で約 2.4 秒）が、読み込み・初回は通常の JDK と同等以下。短時間の CLI では利点が小さい |
| 通常の JDK 21 + Graal コンパイラ jar（jargraal） | Polyglot 25 の Graal コンパイラは JDK 21 の JVMCI と版が合わず起動できない |
| AppCDS（`-XX:+AutoCreateSharedArchive`） | この環境ではセキュリティ製品の JVMTI エージェントのため使用不可。環境によっては JVM 起動の短縮に有効な可能性がある |
| SerialGC | 効果なし |

## 計測・分析の手順

```
# Java（GraalJS）での計測
mvn -pl md2doc4j-mermaid-graaljs test-compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt -Dmdep.includeScope=test
java -cp "md2doc4j-mermaid-graaljs/target/test-classes;md2doc4j-mermaid-graaljs/target/classes;<cp.txt の内容>" \
     io.github.naofum.md2doc4j.mermaid.graaljs.MermaidBenchmark 3

# GraalJS の CPU サンプラー（profiler-tool は GPL+CPE のため、プロジェクトの依存には入れず一時的にクラスパスへ追加）
java -Dpolyglot.cpusampler=true -Dpolyglot.cpusampler.OutputFile=cpusampler.txt -cp "...;profiler-tool.jar;json.jar" \
     io.github.naofum.md2doc4j.mermaid.graaljs.MermaidBenchmark 3 /dbg/mermaid-bundle.js

# Node.js（V8）でのプロファイル（js-bundle/）
MD2DOC4J_NO_MINIFY=1 node bundle.mjs
node --cpu-prof --cpu-prof-dir=out/prof bench.mjs 20
node prof-report.mjs out/prof/<file>.cpuprofile
```

## 今後の候補

- 文書内の複数の図を、複数の Context で並列に描画する（メモリ使用量とのトレードオフ）
- 文書に含まれる図の種類のチャンクを、`prepare()` の時点で先読みする
- Batik の初回 PNG 化（約 1 秒）のさらなる短縮
