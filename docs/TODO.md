# TODO

凡例: `[x]` 完了 / `[ ]` 未着手

## フェーズ準備

- [x] 計画・設計文書（PLAN / ARCHITECTURE / DECISIONS / TODO）
- [x] Maven マルチモジュールの雛形、ライセンス（Apache-2.0）
- [x] SPI `DiagramRenderer` の定義
- [x] 各モジュールの雛形（core / mermaid-cli / mermaid-graaljs / cli / maven-plugin）と `mvn verify` の成功
- [x] POI が出す「Log4j API could not find a logging provider」の解消（`log4j-to-slf4j` を CLI・Maven プラグイン・テストに追加）
- [x] ソースのライセンスヘッダー（`license-header.txt`、`mvn license:format` / `mvn verify` で検査）
- [x] Git リポジトリ初期化、GitHub (`naofum/md2doc4j`) へ公開
- [x] CI（GitHub Actions: JDK 21 でビルド・テスト、JDK 17 で CLI の動作確認）
- [ ] 依存ライセンスチェックの導入

## フェーズ0: スパイク（Mermaid の Java 内描画）✅ 完了 → [SPIKE-MERMAID.md](SPIKE-MERMAID.md)

- [x] mermaid 12.4.1 を IIFE バンドル化して同梱する手順を確立（`md2doc4j-mermaid-graaljs/js-bundle/`）
- [x] GraalJS 25 Context 上で mermaid を初期化（linkedom + 代替 API）
- [x] テキスト幅計測を Java（AWT FontMetrics）で提供
- [x] flowchart / sequence / class / state / er / gantt / pie を SVG 化
- [x] Batik で SVG → PNG 変換（SvgFixup で SVG 2 / CSS3 を補正、日本語表示を確認）
- [x] 初回・2回目以降の描画時間を計測
- [x] GraalJS の成果物・ライセンスを確定（D-007）、バンドルのライセンス集約と検査（`licenses.mjs`）
- [x] 結論を DECISIONS.md（D-008, D-012〜D-014）に記録
- [x] Md2Docx → docx への埋め込みを結合テスト・CLI で確認

## フェーズ1: 最小版 ✅ 完了

- [x] 見出し・段落・テキスト・強調・太字・取り消し線・インラインコード・コードブロック
- [x] ソフト改行: 全角文字どうしの間は空白にしない（それ以外は空白）。`<br>` は改行
- [x] 箇条書き・番号付きリスト（入れ子、開始番号、リストごとに番号を振り直す、項目内の続きの段落・コードの字下げ）
- [x] タスクリスト（☐ / ☑、番号なし）
- [x] 引用（`Quote` スタイル、入れ子は字下げ）・水平線（`HorizontalRule` スタイル）
- [x] コードブロックのスタイル（`SourceCode`: 背景色・枠線・等幅、タブは 4 桁の空白に展開）
- [x] リンク（外部ハイパーリンク、`#見出し` へのリンクはブックマーク。GitHub と同じアンカー規則）
- [x] 画像（ローカルファイル・data URI、PNG/JPEG/GIF/BMP、本文幅への縮小、代替テキスト）。http(s) は取得せず代替テキスト＋警告
- [x] 内蔵テンプレート: A4 縦・余白、内蔵スタイル（`default-styles.xml`）、番号定義（`default-numbering.xml`）
- [x] StyleResolver: styleId → 組み込み名（`heading 1` など。日本語版 Word の文書にも対応）→ 内蔵定義の追加
- [x] 表（ヘッダー行の繰り返し・太字、列の配置、`Table Grid` スタイル）※フェーズ2から前倒し
- [x] CLI: 単一/複数ファイル変換、終了コード（0 / 1 / 2）
- [x] CLI の配布 zip（`bin/md2doc4j`, `bin/md2doc4j.cmd`, `lib/md2doc4j-cli.jar`）
- [x] ゴールデンテスト（`src/test/resources/golden/*.md` → `word/document.xml` を比較、`-Dmd2doc4j.golden.update=true` で更新）
- [x] Word / LibreOffice で PDF 化して目視確認
- [ ] 既知の制限: SVG 画像は未対応

## フェーズ2: GFM + docx テンプレート ✅ 完了

- [x] 表（配置・ヘッダー行・表スタイル）
- [x] タスクリスト（☐ / ☑）
- [x] 取り消し線・自動リンク
- [x] 脚注（Word の脚注。区切り線つきの脚注パートを作成。脚注内の表・画像・図は未対応で警告）
- [x] Alerts（NOTE / TIP / IMPORTANT / WARNING / CAUTION、色付きの左罫線と見出し。見出しの文字は設定で変更可）
- [x] インライン HTML（`<sup>`, `<sub>`, `<kbd>`, `<b>`, `<i>`, `<u>`, `<s>`, `<mark>`, `<code>`, `<a>`, `<img width>`, `<br>`）
- [x] HTML ブロック（jsoup: `<p align>`, `<div>`, `<img>`, `<details>` / `<summary>`, `<h1>`〜, `<ul>` / `<ol>`, `<pre>`, `<hr>`, `<table>`。動画・フォームなどは警告）
- [x] テンプレート読込（本文削除・sectPr 保持）
- [x] StyleResolver（styleId / 組み込み名 / 内蔵定義の追加）
- [x] 表のセル幅の調整（内容の文字数に比例）
- [x] YAML 設定ファイル（`styles`, `alerts.labels`, `links.markdownToDocx`）。CLI `--config`、Maven プラグイン `config`
- [x] 他の `.md` へのリンクを `.docx` へのリンクに変換（CLI `--md-links-to-docx`、Maven プラグインは既定で有効）
- [x] 罫線付きのブロック（コード・引用・Alerts）が続く場合に小さな空き段落を入れて、Word で枠が結合しないようにする
- [ ] テンプレートの番号定義（リスト用のスタイル・番号）の再利用
- [x] HTML の表の変換（`HtmlTableRenderer`、D-044）: `thead` / `tbody` / `tfoot`、`colspan` / `rowspan`（`rowspan="0"` を含む）、セルの中の段落・リスト・`pre`・画像（セルの幅に縮小）・入れ子の表、`caption`、`width` / `align` / `valign` / `bgcolor` / CSS、`border="0"`。Word・LibreOffice で確認（`samples/html-tables.md`）
- [x] HTML の表の中の Markdown（`<td>` の後の空行で HTML ブロックが分かれる書き方。D-045）: 段落・リスト・コード・Markdown の表（入れ子の表）・Mermaid 図（セルの幅に縮小）・Alerts。Word・LibreOffice で確認

## フェーズ3: Mermaid ✅ 完了

- [x] `GraalJsMermaidRenderer` の基本実装（Context 再利用、排他、タイムアウト・例外時の Context 破棄）
- [x] 描画キャッシュ（メモリ / ディレクトリ、SPI に `cacheKey()` を追加）
- [x] 失敗時のフォールバック（警告を出してコードブロックで出力）
- [x] 速度改善（[PERFORMANCE.md](PERFORMANCE.md)）: 読み込み 7 → 4.2 秒、描画 3.7 → 1.5 秒（7 種類）、CLI 9.3 → 4.0 秒
- [ ] 速度改善の続き: 複数 Context での並列描画、図の種類のチャンクの先読み
- [x] 始点側の矢印（`auto-start-reverse`）: 180 度回転したマーカーを生成して marker-start を差し替え（シーケンス図）
- [x] `rgba()` / `hsla()` の透明度を `fill-opacity` / `stroke-opacity` などに変換。`NaN` を含む色は除く
- [x] 図の設定（YAML の `diagram.theme` / `fontFamily` / `fontSize` / `svg`）。キャッシュのキーに含める
- [ ] Linux での日本語フォントの確認（フォントが無い環境では `diagram.fontFamily` で導入済みのフォントを指定）
- [x] 全 23 種類の図の確認（mindmap, gitGraph, journey, timeline, quadrant, sankey, xychart, block, architecture, c4, requirement, packet, kanban、複合状態、シーケンスの loop/alt/note など）。`MoreDiagramsTest`
- [x] architecture: cytoscape 用の canvas の代替（`canvas-stub.mjs`）、c4: `window.screen` の代替
- [x] journey: `<switch>` 内の foreignObject を除き、代わりの text を表示
- [x] PNG + SVG 埋め込み（`asvg:svgBlip`）。Word 用の SVG は `<style>` の規則を各要素に展開（`CssInliner`）。Word で表示を確認
- [x] Java 17 で CLI を実行した場合、GraalJS 描画は読み込まれず、Mermaid はコードとして出力し警告することを確認
- [x] `MmdcMermaidRenderer`: テーマ・フォント・dagre レイアウトの設定、ブラウザの指定（`md2doc4j.mmdc.browser` / `MD2DOC4J_MMDC_BROWSER` → puppeteer の `executablePath`）、ブラウザがない場合の案内。chrome-headless-shell 159 で実描画を確認（Java 17 の CLI からも確認）
- [ ] 既知の制限: c4 の説明文が枠からはみ出すことがある、複合状態から出る線が枠から少し離れる、quadrant の点とラベルが重なる
- [x] 主要な図の種類の確認（flowchart, sequence, class, state, er, gantt, pie）

## フェーズ4: dotx + Maven プラグイン ✅ 完了

- [x] `.dotx` の Content-Type 変換（`TemplateLoader`。形式は拡張子でなく中身で判定。`.dotm` / `.docm` はマクロを除いて警告）。Word で作成した .dotx で、ヘッダー・スタイルが引き継がれることを Word で確認
- [x] Maven プラグイン `convert` goal の雛形（includes / excludes、出力先、テンプレート、skip）
- [x] Maven プラグインで GraalJS 描画を使う方法の整備（plugin の `<dependencies>` に `md2doc4j-mermaid-graaljs` を追加。README に記載）
- [x] プラグインの統合テスト（maven-invoker-plugin: `basic`（.dotx・設定・リンク・除外）、`graaljs`（Java 21 以降のみ）、`skip`）

## フェーズ5: テンプレートなしの体裁指定 ✅ 完了

- [x] YAML `page`: 用紙（A3〜B5・Letter・Legal・寸法指定）・向き・余白（mm / cm / in / pt）。テンプレートがある場合も書いた項目だけ上書き
- [x] YAML `fonts`: 本文・見出し・個別スタイルの欧文 / 和文フォント・大きさ・色・太字。テーマのフォント指定を外して上書き。rPr の子要素はスキーマ順に並べ替え
- [x] 目次（TOC フィールド）: `[TOC]` / `[[_TOC_]]` / `<!-- toc -->`（markdown-toc の生成部分は置き換え）、`toc.atStart`。フィールドの結果に見出しへのリンクを入れ、Word で開くと更新（`updateFields`）。Word・LibreOffice で確認
- [x] Front Matter → 文書プロパティ（title / author / keywords / description / category / date など。他のキーはユーザー設定のプロパティ）。`frontMatter.title` で表題を出力
- [x] 改ページ: `\newpage` / `\pagebreak` / `<!-- pagebreak -->` / CSS の `page-break-before|after`・`break-before|after`、`page.breakBeforeHeading`
- [x] 表紙（`cover`）: Front Matter の title・副題・作成者・日付などを中央に並べ、次の内容を新しいページから始める。表紙にはヘッダー・フッターを出さない
- [x] 見出しの番号付け（`headings.numbering` / `format`）: アウトライン番号を見出しスタイルに結び付ける。目次の項目（更新前）にも同じ番号
- [x] ヘッダー・フッター（`page.header` / `footer`、左・中央・右、`{page}` / `{pages}` / `{today}` / Front Matter の値）、`page.differentFirstPage`。テンプレートのものは内容を置き換え。Word・LibreOffice で確認

## PlantUML ✅

- [x] Apache-2.0 版 `net.sourceforge.plantuml:plantuml-asl` 1.2026.10 を依存にした新モジュール `md2doc4j-plantuml`（Java 17）。`plantuml` / `puml` のコードブロック（D-041）
- [x] JVM 内で描画。レイアウトは Smetana に固定（Graphviz 不要、Windows で EPL の dot を展開しない）。`diagram.plantuml.layout: dot` で Graphviz（D-042）
- [x] PNG は `scale 2`（JSON・YAML・ガント・Salt でも 2 倍）、表示の大きさは SVG から。SVG のメタデータ（図のソース）を埋め込まない
- [x] `@startuml` の自動補完、`diagram.plantuml` の theme / fontFamily / fontSize の差し込み（図の中の指定を優先）
- [x] 構文の誤りは元のソースの行番号付きで警告し、コードとして出力
- [x] 専用の 1 スレッドで順に描画（PlantUML の JVM 全体の状態のため）、タイムアウトでスレッドを入れ替え
- [x] 図の言語ごとの描画エンジンの振り分け（`LanguageRoutingRenderer`）。Mermaid と PlantUML の混在。利用可否の確認・準備は必要な言語だけ（D-043）
- [x] 描画エンジンがない言語ごとの警告（PlantUML: `md2doc4j-plantuml` と `plantuml-asl`、CLI は `lib/` に jar）
- [x] CLI: `md2doc4j-plantuml` を同梱し `plantuml-asl` は除外。起動スクリプトを `-cp "lib/*"` にし、`lib/` に jar を置けば描画（案 A）
- [x] Maven プラグイン: `<dependencies>` に `md2doc4j-plantuml`。統合テスト `src/it/plantuml`
- [x] 10 種類の図（シーケンス・クラス・ユースケース・アクティビティ・状態・コンポーネント・マインドマップ・ガント・WBS・JSON）の描画、Word での SVG 表示を確認。Linux（dot なし）でもクラス図を描けることを確認
- [ ] Ditaa・ELK は ASL 版では使えない（必要なら GPL 版を外部で使う方式を検討）
- [ ] dot と Smetana の見た目の差の確認（複雑なクラス図など）

## リリース（Maven Central。JitPack は 0.3.0 まで）

- [x] Maven Wrapper 3.9.11（`mvnw` / `mvnw.cmd` / `.mvn/wrapper`）を同梱
- [x] JitPack 対応（`jitpack.yml`、`jitpack-build.sh`: groupId を `com.github.naofum.md2doc4j` に、version をタグ名に書き換えて `mvnw install -DskipTests`）
- [x] sources・javadoc の jar を常に生成（JitPack の javadoc 表示、Maven Central の要件）
- [x] CLI の `--version` をマニフェストの `Implementation-Version` から表示
- [x] `.gitattributes`（`mvnw`・`*.sh` は LF、`*.cmd` は CRLF）、ライセンスヘッダーの検査に `*.sh` と統合テストの `*.groovy` を追加
- [x] Linux（WSL Ubuntu、JDK 21、Maven 3.9.11）で JitPack と同じ条件のビルド（47 秒、16 jar）と、JitPack 座標でのライブラリ・Maven プラグイン・CLI の動作確認（Mermaid の PNG + SVG を含む）
- [x] GitHub にリポジトリ `naofum/md2doc4j` を作成して push し、タグを JitPack でビルド（`0.1.0`・`0.2.0`・`0.3.0` すべて成功）
- [x] GitHub Release に CLI の配布 zip を添付（`0.3.1`: `md2doc4j-cli-0.3.1-dist.zip`）
- [x] GitHub Actions で `mvn verify`（`.github/workflows/build.yml`。`main` とタグ `0.3.1` で成功）
- [x] JitPack をやめて Maven Central だけで公開する（D-046）: `jitpack.yml`・`jitpack-build.sh` を削除、次の版は `0.3.1`
- [x] Maven Central: namespace `io.github.naofum` の確認、GPG 公開鍵の登録
- [x] リリース用プロファイル `release`（GPG 署名、`central-publishing-maven-plugin`）。CLI の `-all.jar`・配布 zip は添付しない。署名なし・アップロードなしで bundle の中身（7 モジュール）を確認
- [x] `0.3.1` を Maven Central に公開（7 モジュール。空のローカルリポジトリで Central から Maven プラグイン + `md2doc4j-mermaid-graaljs` を取得し、PNG + SVG 入りの docx ができることを確認）。次の開発版は `0.3.2-SNAPSHOT`
- [x] jar に `META-INF/LICENSE`・`NOTICE` を入れる、`Automatic-Module-Name` を付ける（D-047。`0.3.2` から）
- [x] commons-codec 1.23.0 を md2doc4j-core の直接の依存にする（mvnrepository の CVE-2026-119078 の表示への対応。D-048。`0.3.2` から）
- [x] commons-lang3 3.22.0 を md2doc4j-core の直接の依存にする（CVE-2026-159123・159125・159126 への対応。D-049。`0.3.3` から）
- [x] Mermaid バンドルの domutils の脆弱性（npm、Dependabot）: `overrides` で htmlparser2 12.0.0 にし、domutils 4.1.2 に統一。バンドルを作り直し、`npm audit --omit=dev` 0 件・`vm-test.mjs`・`mvn verify` を確認（D-050。`0.3.4` から）
