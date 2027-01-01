# 設計判断の記録（DECISIONS）

状態: 決定 / 暫定（フェーズ0等で再確認） / 却下

## D-001 新規に開発する（決定）

- miku-md2docx-java を fork せず新規に作る。
- 理由: Mermaid 対応とスタイル割当を中核に据えた設計にしたい。既存は独自 Office コア同梱で拡張しにくい。

## D-002 groupId・パッケージ名（決定）

- groupId: `io.github.naofum.md2doc4j`
- ルートパッケージ: `io.github.naofum.md2doc4j`
- 理由: Maven Central の名前空間（`io.github.<GitHubユーザー名>`）に適合する。

## D-003 docx 生成に Apache POI を使う（決定）

- 採用: Apache POI (XWPF) 6.0.0 + `poi-ooxml-full`（全スキーマ）
- 比較: docx4j（Apache-2.0）は表現力が高いが依存が重く、JAXB 系の構成が複雑。
- 番号付きリスト・フィールド・SVG 埋め込みなど XWPF に高水準 API がない部分は CT* クラス（XMLBeans）で直接操作する。
- `poi-ooxml-lite` には表スタイルの条件付き書式（`CTTblStylePr`）などの型がないため、フェーズ1で `poi-ooxml-full` に切り替えた。

## D-004 Java バージョン（決定）

- core / cli / maven-plugin / mermaid-cli: Java 17（`maven.compiler.release=17`）
- mermaid-graaljs: Java 21
- 理由: Polyglot 25.x のフォールバックランタイムは JDK 21 以降をサポート対象としている。GraalJS 25.0 は LTS。

## D-005 Markdown パーサーに commonmark-java を使う（決定）

- 採用: commonmark-java 0.33.0 + 拡張（gfm-tables, gfm-strikethrough, task-list-items, autolink, footnotes, gfm-alerts, heading-anchor）。yaml-front-matter 拡張はフェーズ5で削除（D-035）
- 比較: flexmark-java は機能が多いが 2023 年以降更新が停滞している。

## D-006 Mermaid は Java 内完結を既定とし、描画エンジンを差し替え可能にする（決定）

- SPI `DiagramRenderer` を ServiceLoader で検出する。
- 既定実装: `md2doc4j-mermaid-graaljs`（GraalJS + mermaid.js + Batik）
- 代替実装: `md2doc4j-mermaid-cli`（mmdc 外部プロセス）
- 外部 HTTP サーバー（Kroki 等）は安定性の理由で既定にしない（必要なら将来プラグインとして追加）。

## D-007 GraalJS の成果物とライセンス（決定）

- 採用: `org.graalvm.polyglot:polyglot` + `org.graalvm.polyglot:js-community` 25.0.5.1（LTS）
- 依存を含めて UPL-1.0 / MIT / Unicode-ICU であることを POM で確認した（Oracle GraalVM の GFTC 成果物は含まない）。
- 25.x 後半では `js-community` が非推奨表示だが、25.0 LTS では利用可能。更新時に推奨座標とライセンスを再確認する。

## D-008 mermaid-java に依存せず、自前で実装する（決定）

- フェーズ0で、GraalJS 25 + mermaid 12 + linkedom + 自前の代替 API + Batik により主要7種類の図を描画できた（[SPIKE-MERMAID.md](SPIKE-MERMAID.md)）。
- mermaid-java のコードは流用していない（参考にしたのは「GraalJS + Batik」という方式のみ）。

## D-009 図の埋め込み形式（決定）

- PNG（Batik で 2 倍の解像度）を必須とし、SVG を Office の拡張（`a:blip/a:extLst` の `asvg:svgBlip`）で追加する。SVG 対応の Word（2016 以降）はベクターで表示・印刷し、非対応のアプリは PNG を表示する。
- Word の SVG 表示は `<style>` の規則を一部しか適用しない（mindmap の線が塗りつぶされるなど）ため、Word 用の SVG は規則を各要素の `style` 属性に展開する（`CssInliner`: 詳細度・出現順・`!important` を CSS と同じに扱う）。
- 設定 `diagram.svg: false` で SVG を埋め込まない。

## D-010 CLI の実行 jar には GraalJS 描画を同梱する（決定）

- `md2doc4j-cli-<version>-all.jar` に mermaid-graaljs を含める（雛形時点で約 62MB）。
- Java 17 で実行した場合、Java 21 向けクラスは ServiceLoader で読み込めないため `DiagramRenderers` が無視し、mmdc などの他の描画エンジンを使う。

## D-011 Maven プラグインは既定で GraalJS 描画を含めない（暫定）

- 理由: 依存が大きく、ビルド JDK が 17 の利用者もいるため。利用者がプラグインの `<dependencies>` に `md2doc4j-mermaid-graaljs` を追加して有効にする。
- 図の描画エンジンが見つからない場合、Mermaid はコードブロックとして出力する。

## D-012 mermaid 12 を dagre レイアウトで使い、elkjs を同梱しない（決定）

- mermaid 12 の既定レイアウトは `elk`（elkjs, EPL-2.0）。Apache-2.0 で配布する jar に EPL のコードを含めないため、esbuild でスタブに置き換え、`layout: 'dagre'`（MIT）を指定する。
- 利用者が `layout: elk` や `flowchart-elk` を指定した場合は描画エラーとなり、コードブロックで出力される。

## D-013 mermaid のバンドルは生成物をリポジトリに含める（決定）

- `md2doc4j-mermaid-graaljs/js-bundle/`（npm + esbuild）で `mermaid/`（`shim.js`・`mermaid-bundle.mjs`・`chunks/`）と `THIRD-PARTY-NOTICES.txt` を生成し、`src/main/resources` にコミットする。
- 理由: Maven のビルドに Node.js を必要としないため。mermaid の更新時のみ `npm install && npm run bundle` を実行する。

## D-014 DOM は linkedom、レイアウト計算は自前の代替 API（決定）

- linkedom（ISC）で DOM を提供し、getBBox などのレイアウト API は `geometry.mjs` / `path.mjs` / `cascade.mjs` で実装する。文字幅は Java の AWT で計測する（Batik の描画と同じフォント系）。
- Batik が SVG 2 / CSS3 を解釈できないため、PNG 化の前に `SvgFixup` で補正する。docx に埋め込む SVG も補正後のものとする。

## D-015 mermaid は ES モジュールに分割し、図の種類ごとに遅延読み込みする（決定）

- esbuild の ESM コード分割を使い、起動時は 656 KB だけを読み込む。チャンクは `ClasspathFileSystem`（読み取り専用・仮想ルート配下のみ）経由で jar から読む。
- DOM の代替（`shim.js`）は ESM とは別のスクリプトとして先に実行する（分割ビルドでは import の評価順が保証されないため）。
- 速度改善の詳細と計測結果は [PERFORMANCE.md](PERFORMANCE.md)。

## D-016 mermaid のソースへのパッチ（決定）

- `js-bundle/patches.mjs` で、動作を変えずに GraalJS のインタプリタで遅い箇所（`assignWithDepth`, `__name`）を置き換える。
- 対象の文字列が見つからない場合はビルド時に警告し、パッチなしでバンドルする（mermaid の更新で壊れない）。
- パッチ前後で SVG 出力が同一であることを `vm-test.mjs` の出力比較で確認する。

## D-017 図の描画結果をキャッシュする（決定）

- `DiagramRenderer#cacheKey()`（SPI に追加、既定は `null` = キャッシュしない）と、言語・ソースの SHA-256 をキーにする。
- 既定はメモリ（同じ `Md2Docx` インスタンス内）。CLI は `--diagram-cache <dir>`、Maven プラグインは既定で `target/md2doc4j-cache`。
- GraalJS 描画エンジンのキーには、同梱バンドルのハッシュ・Java 側の補正の版（`RENDER_VERSION`）・フォント設定を含める。

## D-018 CLI の起動スクリプトで C1 コンパイラのみを使う（決定）

- 配布 zip の `bin/md2doc4j(.cmd)` は `-XX:TieredStopAtLevel=1` を既定にする（`JAVA_OPTS` で上書き可）。
- 理由: 短時間で終わる JVM では C2 のコンパイル負荷が GraalJS の実行を遅くするため（図 1 つで 7.1 → 4.0 秒、7 種類で 11 → 7 秒）。
- ライブラリ・Maven プラグインは利用者の JVM 設定に従う（強制しない）。

## D-019 内蔵テンプレートはコードと XML リソースで作る（決定）

- バイナリの `default-template.docx` は置かず、`default-styles.xml`（styles.xml の内容）と `default-numbering.xml` から文書を作り、A4 縦・余白（上下 25mm・左右 20mm）を設定する。
- 理由: 差分を確認しやすく、テンプレートに足りないスタイルを追加する定義としても再利用できる（StyleResolver）。
- スタイルの styleId は英語版 Word の既定（`Heading1`, `Quote`, `ListParagraph` など）に合わせ、独自のもの（`SourceCode`, `VerbatimChar`, `Figure`, `HorizontalRule`, `TableText`）は customStyle とする。

## D-020 テンプレートのスタイルは組み込み名でも探す（決定）

- 日本語版 Word の文書は見出し 1 の styleId が `1`、標準が `a` などになるが、`w:name` は言語によらず `heading 1` / `Normal`。
- StyleResolver は styleId → 組み込み名（大文字小文字・空白を無視）の順で探し、なければ内蔵定義を追加する（basedOn・next も同じ方法で解決する）。

## D-021 画像の扱い（決定）

- ローカルファイルと base64 の data URI に対応。形式は中身で判定（PNG / JPEG / GIF / BMP）。
- http(s) の画像は取得しない（オフライン変換・意図しない通信の防止）。代替テキストを出力し警告する。取得するオプションは必要になれば追加する。
- 96 dpi とみなし、本文幅（リスト・引用の字下げを除く）と本文高さの 9 割に収まるよう縮小する。代替テキストは `wp:docPr/@descr` に入れる。

## D-022 改行の扱い（決定）

- ソフト改行（段落内の改行）は空白にするが、前後が全角文字（漢字・かな・全角記号など）のときは何も入れない（日本語の文章に不要な空白が入らないように）。
- ハード改行（行末の空白 2 つ・`\`）と `<br>` は改行にする。

## D-023 HTML ブロックは jsoup で解析し、README でよく使う範囲だけ変換する（決定）

- jsoup（MIT）で HTML ブロックを解析し、段落・見出し・画像・リンク・リスト・`<details>`・表（D-044）などを Word の要素に変換する。動画・フォームなどは警告して出力しない。
- インライン HTML（commonmark は開始タグと終了タグを別のノードにする）は、書式タグの入れ子を数えて run に反映する（`InlineFormat`）。

## D-024 脚注は Word の脚注にする（決定）

- 参照の位置で脚注を作り、定義の内容（段落・リスト・コード）を脚注本文に出力する。同じ脚注への複数の参照は、それぞれ別の脚注になる（Word では 1 つの脚注を複数箇所から参照しない）。
- 脚注パートがなければ、区切り線（id -1）と継続区切り線（id 0）を含めて作る。
- 脚注内の表・画像・Mermaid 図は未対応（POI では脚注パートへの画像の関連付けができないため）。警告して代替の文字を出力する。

## D-025 Alerts は種類ごとの段落スタイルにする（決定）

- `AlertNote` / `AlertTip` / `AlertImportant` / `AlertWarning` / `AlertCaution`（GitHub と同じ色の左罫線）。先頭に種類の見出し（太字・色付き）の段落を出す。
- 見出しの文字は既定で GitHub と同じ英語。設定ファイルの `alerts.labels` で変更できる（日本語化など）。

## D-026 設定ファイルは YAML（決定）

- `Md2DocxConfig.load(Path)`（SnakeYAML Engine）。現時点のキー: `styles`, `alerts.labels`, `links.markdownToDocx`。
- `styles` のキーは別名（`heading1`, `code` など）または内蔵 styleId。未知のキーは変換結果の警告にする（エラーにはしない）。値の型が不正な場合はエラー。
- 用紙・フォントなどテンプレートなしの体裁指定（フェーズ5）も同じファイルに追加する。

## D-027 他の Markdown へのリンクの変換（決定）

- 相対リンク `xxx.md` / `xxx.markdown`（`#見出し` 付きも可）を `xxx.docx` にし、見出しはブックマーク名（`w:anchor`）に変換する。
- ライブラリ・CLI は既定で無効（`--md-links-to-docx`）。ディレクトリ単位で変換する Maven プラグインは既定で有効。

## D-028 図の設定は DiagramRequest のオプションで渡す（決定）

- SPI の `DiagramRequest` に `options`（`theme`, `fontFamily`, `fontSize`）を追加。設定ファイルの `diagram` セクションから渡す。描画エンジンは解釈できないキーを無視する。
- 描画結果のキャッシュのキーにオプションを含める。GraalJS 描画エンジンは補正処理を変えたら `RENDER_VERSION` を上げてキャッシュを無効にする。

## D-029 Batik 向けの SVG 補正の範囲（決定）

- フェーズ0の補正に加え: `auto-start-reverse` は始点用に 180 度回転したマーカーを複製、`rgba` / `hsla` の透明度は `*-opacity` に分離、`NaN` を含む色・`filter: brightness()` などの関数値・SVG 1.1 にない基準線の値は除去、`<switch>` 内の foreignObject は除去して代わりの text を使う。
- mermaid の JS 側では、cytoscape（architecture 図）用に何も描かない canvas を、c4 図用に `window.screen` を用意する。

## D-030 Java 17 での Mermaid（決定）

- Java 17 では GraalJS 描画エンジンが読み込まれない。他の描画エンジン（mmdc）もなければ、Mermaid はコードブロックとして出力し、「Java 21 以降または mmdc が必要」と警告する（`--diagram-renderer none` 指定時は警告しない）。
- mmdc（puppeteer）が使うブラウザは `md2doc4j.mmdc.browser` / 環境変数 `MD2DOC4J_MMDC_BROWSER` で指定でき、puppeteer の設定（`-p`）の `executablePath` に渡す。puppeteer が期待する版と異なるブラウザ（例: 158 に対し 159）でも動作した。

## D-031 テンプレートの形式は中身で判定する（決定）

- テンプレートは `OPCPackage` で開き、本文の Content-Type が テンプレート（.dotx）/ マクロ付き（.docm / .dotm）なら `replaceContentType` で通常の文書に変える。拡張子は見ない。
- マクロ（`vbaProject` と `wordVbaData` の関連先）は取り除き、警告を出す。.docx にマクロが残ると Word が開けないため。
- Word 文書でないファイルは「Not a Word document or template」で失敗する。変換の失敗のメッセージには原因のメッセージを含める。

## D-032 Maven プラグインでの GraalJS（決定）

- プラグインは Java 17 で動くよう GraalJS 描画エンジンを依存に含めず、利用者がプラグインの `<dependencies>` に追加する（専用のプロファイルや別プラグインは作らない）。
- 統合テストは maven-invoker-plugin（`src/it`）。GraalJS のテストは `invoker.java.version = 21+` で Java 21 以降に限る。`-DskipTests` で統合テストも省略する。

## D-033 体裁の設定はテンプレートより優先する（決定）

- 設定ファイルの `page` / `fonts` は、テンプレートなしの文書だけでなくテンプレートを指定した文書にも適用し、書いた項目だけを上書きする（明示した設定を優先する）。
- `fonts` はスタイル（本文は docDefaults と Normal）の rPr を書き換える。テンプレートのテーマのフォント指定（`asciiTheme` など）はフォント名より優先されるため外す。POI の rPr は子要素を末尾に追加するため、書き換え後にスキーマの順に並べ替える。
- B4 / B5 は JIS の寸法（日本の文書で一般的なため）。長さの単位を省略した数値は mm。

## D-034 目次は TOC フィールドに見出しへのリンクを入れて出力する（決定）

- 目次の位置は `[TOC]` / `[[_TOC_]]`（GitLab）/ `<!-- toc -->`（markdown-toc。`<!-- tocstop -->` までの生成済みリストは取り除く）。`toc.atStart` で位置の指定がない文書にも入れられる。
- `TOC \o "1-n" \h \z \u` フィールドの結果に、見出しのブックマークへのリンクを入れる（ページ番号なし）。更新しなくても目次として読め、LibreOffice でも表示される。`settings.xml` の `updateFields` で Word で開いたときに更新を促す（`toc.updateOnOpen: false` で無効）。
- 目次の見出しは `TOC Heading`（本文レベル）、項目は `toc 1`〜`toc 6` の内蔵スタイル。表題（Title）は目次に載らないよう本文レベルにした。

## D-035 Front Matter は自前で解釈する（決定）

- 先頭の `---` 〜 `---`（または `...`）を snakeyaml-engine で読み、対応付け（キー: 値）の場合だけ Front Matter とする。commonmark の yaml-front-matter 拡張は、YAML として不正なものや Markdown の水平線 + 見出しも取り除いてしまうため使わない（依存から削除）。
- title / author(s) / subject / description / keywords / category / date / status / version を文書のプロパティに、それ以外の文字・数値・真偽値はユーザー設定のプロパティにする（Word の DOCPROPERTY で参照できる）。

## D-036 改ページ（決定）

- `\newpage` / `\pagebreak`（pandoc と同じ）、`<!-- pagebreak -->`、HTML の CSS `page-break-before|after` / `break-before|after`、`page.breakBeforeHeading`。
- 次のブロックの段落に `pageBreakBefore` を付ける（空の段落を作らない）。次が表の場合は表の段落には効かないため、小さな段落を前に置く。文書の先頭では改ページしない。

## D-037 見出しの番号は Word のアウトライン番号にする（決定）

- 番号の文字を見出しに書き込まず、マルチレベルの番号定義（`pStyle` で見出しスタイルに結び付け、番号の後は空白）を作り、見出しスタイルの `numPr` で参照する。Word で見出しを追加・移動しても番号が付け直される。
- 書式は Word の lvlText と同じ（`%1.` / `%1.%2` / `第%1章` など）。既定は `%1.`、`%1.%2`、`%1.%2.%3` …。
- 目次の見出し（見出し 1 が元）は番号を打ち消す（numId 0）。更新前の目次の項目にも、見出しを数えて同じ番号を付ける。

## D-038 ヘッダー・フッターは置き換えの書式で指定する（決定）

- `page.header` / `page.footer` は文字（中央揃え）または `{left, center, right}`（本文の幅に合わせた中央・右のタブ）。`{page}` / `{pages}` は PAGE / NUMPAGES フィールド、`{today}` は変換日、その他は Front Matter の値（値がなければ空にして警告）。
- テンプレートに既定のヘッダー・フッターがあれば内容を置き換える。`page.differentFirstPage: true` で 1 ページ目を空にする（`titlePg`）。

## D-039 表紙（決定）

- `cover` を指定すると、Front Matter の title（Title スタイル）、副題（Subtitle）、行（Cover Text。既定は `{author}` と `{date}`）をページの上から 4 分の 1 ほど下げて中央に並べ、次の内容を新しいページから始める。値のない行は出さない。
- 表紙を作る場合、`page.differentFirstPage` の既定は true（表紙にヘッダー・フッターを出さない）。`frontMatter.title` より優先する。

## D-040 JitPack で公開する（決定 → D-046 で廃止）

- `0.1.0`〜`0.3.0` は JitPack で配布した。`0.3.1` 以降は Maven Central だけで公開する（D-046）。以下は当時の内容。
- Maven Wrapper（3.9.11）を同梱し、`jitpack.yml` で `openjdk21` と `jitpack-build.sh` を指定する。JitPack の既定の Maven や Java 8 に依存しない。
- JitPack のマルチモジュールは groupId が `com.github.<ユーザー>.<リポジトリ>` になる。Maven プラグインは `META-INF/maven/plugin.xml` に groupId・version を埋め込むため、ビルド前に pom の groupId を JitPack の groupId に、`versions:set` で version をタグ名に置き換える（`jitpack-build.sh`。統合テストの pom は対象外）。プラグインの `extraArtifact` は `${project.groupId}` を使う。
- JitPack ではテストを実行しない（`install -DskipTests`。統合テストも省略される）。リリース前に手元で `mvn verify` を実行する。
- CLI の `--version` はマニフェストの `Implementation-Version` から取る（pom の version を書き換えても表示がずれない）。
- sources・javadoc の jar を常に生成する（JitPack の javadoc 表示と Maven Central の要件）。
- `.gitattributes` で `mvnw` と `jitpack-build.sh` を LF に固定する（Windows でコミットしても JitPack の Linux で動く）。ライセンスヘッダーの検査に `*.sh` と `*.groovy`（統合テスト）を加える。
- Maven Central は JitPack の後に対応する（署名・配布プラグイン・namespace の確認が別途必要。docs/RELEASE.md）。

## D-041 PlantUML は Apache-2.0 版（plantuml-asl）を依存にする（決定）

- PlantUML 本体（GPLv3）は同梱・依存できないため、公式の Apache-2.0 版 `net.sourceforge.plantuml:plantuml-asl`（Maven Central）を使う。JVM 内で描画し、外部コマンドは不要。Java 11 以降で動く（class の版 55）。
- ASL 版では Ditaa・Jcckit・ELK レイアウトは使えない（GPL / EPL 版のみ）。UML・マインドマップ・ガント・WBS・JSON / YAML などは使える。
- `plantuml-asl` の jar には Windows 用の Graphviz（`windowsdot/graphviz.dat`、EPL-1.0）と jlatexmath のフォント（Knuth・OFL など）が含まれる。**依存としては許容する**（POM と Java のソースは Apache-2.0。EPL のバイナリは dot のレイアウトを選んだ場合にだけ `%TEMP%\_graphviz` に展開される）。
- md2doc4j の配布物には PlantUML を同梱しない（案 A）。描画エンジンは別モジュール `md2doc4j-plantuml`（Java 17）。ライブラリ・Maven プラグインの利用者は依存に追加する（`plantuml-asl` は推移的に入る）。
- CLI の fat jar は `md2doc4j-plantuml` だけを含み、`plantuml-asl` は除外する。起動スクリプトは `-jar` から `-cp "lib/*"` に変え、利用者が `lib/` に `plantuml-asl-<version>.jar` を置けば描画できる。jar がなければ描画エンジンは利用不可になり、PlantUML の図はコードとして出力して警告する（PlantUML のクラスは `PlantUmlEngine` からだけ参照し、jar がなくても読み込みで失敗しない）。

## D-042 PlantUML の描画の方針（決定）

- **レイアウトは Smetana に固定**（`!pragma layout smetana` を差し込む）。Graphviz の dot をインストールしなくても、Linux・CI でクラス図・ユースケース図・状態遷移図を描ける。EPL のバイナリの展開も起きない。`diagram.plantuml.layout: dot` で Graphviz を使える。図の中に `!pragma layout` があればそれを優先する。
- **メタデータを埋め込まない**（`FileFormatOption(…, false)`、`<?plantuml…?>` も除去）。docx に図のソースを残さない。
- **PNG は `scale 2`**（表示の 2 倍）。`skinparam dpi` は JSON・YAML・ガント・Salt で効かないため。表示の大きさは SVG の width / height から取る（図の中で scale を指定しても崩れない）。
- `diagram.plantuml` の theme / fontFamily / fontSize は、開始行の直後に `!theme` / `skinparam defaultFontName` / `skinparam defaultFontSize` として差し込む（図の中の指定が後にあればそちらが優先）。開始行がなければ `@startuml`〜`@enduml` で囲む。Mermaid の `diagram.theme` とは名前が違うため別の項目にする。
- PlantUML は JVM 全体で共有する状態（セキュリティの設定など）を持つため、描画は専用の 1 つのスレッドで順に行う。タイムアウトしたらそのスレッドを捨て、次からは新しいスレッドで描画する（止められない描画が残ることはある）。
- セキュリティの設定（`PLANTUML_SECURITY_PROFILE`、既定は LEGACY）は JVM 全体の設定なので、md2doc4j からは変えない。制限したい場合は利用者がシステムプロパティで指定する。
- 構文の誤りは例外にし（元のソースの行番号を付ける）、md2doc4j の通常の失敗時の動作（コードとして出力して警告）に任せる。
- キャッシュのキーは `plantuml/<PlantUML の版>/<RENDER_VERSION>` と設定。

## D-043 図の言語ごとに描画エンジンを振り分ける（決定）

- 描画エンジンの名前もインスタンスも指定しない場合（既定）は、検出したすべての描画エンジンを優先度順に持ち、図の言語ごとに「対応していて利用可能な最初のもの」を使う（`LanguageRoutingRenderer`）。Mermaid と PlantUML を 1 つの文書に混在できる。
- 利用可否の確認（mmdc の起動など）は、その言語の図が文書にあるときだけ行う。描画の準備（GraalJS の読み込みなど）も、新たに描画する図がある描画エンジンだけで行う。
- キャッシュは描画エンジンごとに持つ（キャッシュのキーが描画エンジンごとに違うため）。
- `--diagram-renderer graaljs` などで名前を指定した場合や、インスタンスを渡した場合は、従来どおりそれだけを使う。
- 描画エンジンがない言語は種類ごとに警告する（Mermaid: Java 21 以降か mmdc、PlantUML: `md2doc4j-plantuml` と `plantuml-asl`）。

## D-044 HTML の表（決定）

- `<table>` は Word の表にする（`HtmlTableRenderer`）。スタイルは Markdown の表と同じ（`styles.table` / `tableText`）にして見た目をそろえる。
- セルの配置は HTML の規則に従う（行ごとに、上の行の `rowspan` で埋まったマスを飛ばして置く）。`colspan` は `gridSpan`、`rowspan` は `vMerge`（restart / continue）。`rowspan="0"` は行グループ（`thead` / `tbody` / `tfoot`）の最後まで。セルが足りない行は空のセルで埋める。結合が重なったマスは空のセルにする。列数は Word の上限（63）まで。
- `tfoot` は表の最後に置く。`thead` の行と、すべてが `th` の先頭行は見出し行（繰り返し・表スタイルの見出しの書式）。`th` は太字（配置は指定がなければ左。Markdown の表に合わせる）。
- 列幅: 結合のないセルの `width`（px・pt・em・%）を優先し、残りの列は文字の幅に比例させる。表の `width` がなければ本文（入れ子ならセル）の幅いっぱい。ただし全列に幅の指定があればその合計にする。
- セルの中は HTML ブロックと同じ処理で出力する（段落・リスト・`pre`・画像・入れ子の表）。段落スタイルは Table Text。画像はセルの幅に縮小する。セルが表で始まる場合は先頭の空の段落を除き、表で終わる場合は段落を足す（Word の規則）。
- `caption` は表の前の段落（Caption スタイル、次の段落と同じページ）。`align`（表の位置・セルの文字）、`valign`、`bgcolor` と CSS（`text-align`・`vertical-align`・`width`・`background(-color)`。色は #rgb・#rrggbb・rgb()・主な色名）。`border="0"` / `border: none` は罫線なし。
- 脚注の中の表は、Markdown の表と同じく警告して出力しない。
- 見出し行の段落は「次の段落と同じページに」を付け、見出し行だけがページの末尾に残らないようにする。
- HTML の表の中の Markdown（空行で HTML ブロックが分かれる書き方）は D-045 で対応した。

## D-045 HTML の表の中の Markdown（決定）

- GitHub の README によくある書き方（`<td>` の後に空行を入れてセルの中に Markdown を書く）は、CommonMark の規則で HTML ブロックが空行で終わるため、表が「HTML ブロック・Markdown のノード・HTML ブロック…」に分かれる。
- 閉じていない `<table>` を含む HTML ブロック（`<table` の数が `</table>` より多い。コメントの中は数えない）を見つけたら、同じ親の後続のノードを `</table>` で閉じるまで集める。HTML ブロックはそのまま、Markdown のノードは目印の要素（`<md2doc4j-markdown data-index="n">`）に置き換えて 1 つの HTML にし、jsoup で解析する。
- 目印の位置で、その Markdown のノードを通常どおり出力する。セルの中なら段落スタイルは Table Text、画像・図はセルの幅に縮小、Markdown の表は入れ子の表になる。集めたノードは、通常の巡回では飛ばす（`visitChildren` で除く。巡回中に AST を変更しない）。
- 列幅の計算には、セルの中の Markdown の文字も含める。
- `</table>` がないまま親の終わりに達した場合は、そこまでを表として出力し、警告する。
- 対象は表だけ。`<details>` や `<div>` の中の Markdown は従来どおり（開始と終了の HTML ブロックを別々に処理し、間の Markdown はそのまま出力するので、結果は同じになる）。

## D-046 Maven Central だけで公開する（決定。D-040 を廃止）

- JitPack をやめ、ライブラリ・Maven プラグインは Maven Central だけで公開する。座標は `io.github.naofum.md2doc4j`（namespace `io.github.naofum` は確認済み）。JitPack では groupId が `com.github.naofum.md2doc4j` に変わり、座標が 2 種類になるため。
- `jitpack.yml` と `jitpack-build.sh` を削除する。既存のタグ（`0.1.0`〜`0.3.0`）の JitPack の成果物は残る。
- Central の最初の版は `0.3.1`。タグ `0.3.0` は JitPack 用の設定のコミットを指しているため打ち直さず、タグとソースを 1 対 1 に保つ。
- 親 pom の `release` プロファイルで、`maven-gpg-plugin`（3.2.8）で署名し、`central-publishing-maven-plugin`（0.12.0）で全モジュールを 1 つの deployment にまとめてアップロードする。自動では公開しない（`autoPublish=false`。Central Portal で確認してから Publish）。認証は settings.xml の server `central`（ユーザートークン）。
- pom の version は通常 `-SNAPSHOT`。リリース時に `versions:set` でリリース版にして `mvn -P release deploy` し、コミット・タグの後に次の SNAPSHOT にする（docs/RELEASE.md）。
- CLI の中身をすべて含む jar（`-all.jar`、約 75 MB）と配布 zip（約 65 MB）は Maven の成果物として添付しない（shade の `outputFile`、assembly の `attach=false`）。他のライブラリを丸ごと含むため Central にはふさわしくなく、zip は GitHub Releases で配布する。`md2doc4j-cli` の jar（CLI のクラスだけ）は Central に上げる。
- Maven Wrapper（3.9.11）は残す（`central-publishing-maven-plugin` は Maven 4 では動かない）。

## D-047 jar の LICENSE・NOTICE と Automatic-Module-Name（決定）

- すべての jar（本体・sources）の `META-INF/` に、リポジトリ直下の `LICENSE` と `NOTICE` を入れる（親 pom の `<resources>` で `${maven.multiModuleProjectDirectory}` から取り込む。`src/main/resources` は従来どおり）。
- 各 jar のマニフェストに `Automatic-Module-Name` を付ける。名前はモジュールの最上位のパッケージに合わせる（各モジュールの pom の `module.name`）。公開後は変えない。

  | モジュール | Automatic-Module-Name |
  |---|---|
  | md2doc4j-core | `io.github.naofum.md2doc4j` |
  | md2doc4j-mermaid-cli | `io.github.naofum.md2doc4j.mermaid.cli` |
  | md2doc4j-mermaid-graaljs | `io.github.naofum.md2doc4j.mermaid.graaljs` |
  | md2doc4j-plantuml | `io.github.naofum.md2doc4j.plantuml` |
  | md2doc4j-cli | `io.github.naofum.md2doc4j.cli` |
  | md2doc4j-maven-plugin | `io.github.naofum.md2doc4j.maven` |

- モジュール間でパッケージは重ならない（分割パッケージなし）。`module-info.java` は書かない（依存の POI・GraalJS などのモジュール対応に左右されないため）。
- `Automatic-Module-Name` があると maven-javadoc-plugin がモジュールパスで javadoc を作ろうとし、GraalJS の pom 形式の依存（`js-community`）で失敗するため、`legacyMode`（クラスパス）で作る。

## D-048 commons-codec を直接の依存にする（決定）

- POI 6.0.0 の依存には commons-codec への経路が 2 つあり、深さが同じ（`poi-ooxml → poi → commons-codec 1.23.0` と `poi-ooxml → commons-compress 1.28.0 → commons-codec 1.19.0`）。Maven は先に宣言された `poi` の 1.23.0 を選ぶが、mvnrepository などの解析では 1.19.0 と判定され、CVE-2026-119078（1.16.0 以上 1.23.0 未満）の警告が出る。
- md2doc4j-core で commons-codec（親 pom の `commons-codec.version`、1.23.0）を直接の依存にし、どの解決方法でも 1.23.0 に決まるようにする（xlsx2pdf4j と同じ対応）。
- md2doc4j・POI は CVE の対象の Blake3 を使わないため実害はない。POI が 1.23.0 以降を指定する版に上がったら、この依存は外してよい。


## D-049 commons-lang3 を直接の依存にする（決定）

- POI 6.0.0 の commons-compress 1.28.0 が commons-lang3 3.18.0 を指定している。3.18.0 は CVE-2026-159123（LocaleUtils の DoS。3.21.0 で修正）、CVE-2026-159125（DurationFormatUtils.formatPeriod の DoS。3.21.0 で修正）、CVE-2026-159126（ExceptionUtils.getRootCauseStackTrace のインジェクション。3.22.0 で修正）の対象。
- md2doc4j-core で commons-lang3 3.22.0（親 pom の `commons-lang3.version`）を直接の依存にし、すべての 3 件を修正した版に決まるようにする（D-048 の commons-codec と同じ対応）。
- POI が 3.22.0 以降を指定する版に上がったら、この依存は外してよい。

## D-050 Mermaid バンドルの domutils を修正済みにする（決定）

- Dependabot が、`md2doc4j-mermaid-graaljs/js-bundle/package-lock.json` の domutils 3.2.2 について CVE（GHSA-42h4-gpjh-8xhf ほか 5 件、4.0.2 以下が対象）を警告した。
- 原因は `linkedom 0.18.15 → htmlparser2 10.1.0 → domutils 3.2.2`。`css-select` 側は domutils 4.1.2 を使っている。
- `package.json` の `overrides` で `htmlparser2` を 12.0.0（domutils ^4.0.2 → 4.1.2）に固定し、`npm install` と `npm run bundle` でバンドルを作り直す。htmlparser2 12 は linkedom が使う `Parser` と `DomUtils` の再エクスポートを持ち、`linkedom` の動作に問題はない（`vm-test.mjs` と GraalJS のテストで確認）。
- `npm audit --omit=dev` は 0 件になる。`shim.js` は 304 KB → 206 KB に小さくなった。
- `licenses.mjs` が出力する `THIRD-PARTY-NOTICES.txt` の説明文が、実際のバンドル構成（splitting 前の `mermaid-bundle.js`）のままになっていたので、現在の構成（`mermaid/mermaid-bundle.mjs`・`mermaid/shim.js`・`mermaid/chunks/*.mjs`）に合わせて直した。
