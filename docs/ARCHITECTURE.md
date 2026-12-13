# アーキテクチャ

## 1. モジュール構成

```
md2doc4j/                      親 POM（依存バージョン管理）
├─ md2doc4j-core               ライブラリ本体（Java 17）
├─ md2doc4j-mermaid-graaljs    既定の Mermaid 描画：GraalJS + mermaid.js（Java 21）
├─ md2doc4j-mermaid-cli        差し替え用 Mermaid 描画：mermaid-cli (mmdc) を外部プロセスで実行
├─ md2doc4j-plantuml           PlantUML 描画：Apache-2.0 版 plantuml-asl を JVM 内で実行（Java 17）
├─ md2doc4j-cli                CLI（picocli、全部入り実行 jar。PlantUML 本体は含めず lib/ に置く）
└─ md2doc4j-maven-plugin       Maven プラグイン（goal: convert）
```

将来追加予定: `md2doc4j-bom`（利用者向け依存バージョン一括管理）。

## 2. 変換の流れ

```
Markdown テキスト
   │  commonmark-java（GFM 拡張: tables, strikethrough, task-list, autolink, footnotes, alerts）
   ▼
AST (org.commonmark.node.Node)
   │  DocxRenderer（AST を巡回する Visitor）
   │    ├─ StyleResolver   Markdown 要素 → Word スタイル（styleId）を解決
   │    ├─ NumberingManager リスト → numbering.xml の num を発行
   │    ├─ ImageEmbedder   画像の読込・本文幅への縮小・埋め込み
   │    └─ DiagramRenderer ```mermaid 等のコードブロック → 画像（SPI）
   ▼
XWPFDocument（テンプレートから生成、本文のみ差し替え）
   ▼
.docx
```

## 3. 公開 API（core）

パッケージ `io.github.naofum.md2doc4j`

```java
Md2Docx converter = Md2Docx.builder()
        .template(Path.of("template.docx"))   // .docx / .dotx（省略時は内蔵テンプレート）
        .styleConfig(Path.of("style.yaml"))  // 省略可
        .baseDirectory(Path.of("docs"))      // 相対パス画像の基準
        .build();
converter.convert(Path.of("README.md"), Path.of("README.docx"));
```

## 4. 図の描画 SPI

パッケージ `io.github.naofum.md2doc4j.spi`

```java
public interface DiagramRenderer {
    String name();                         // 例: "graaljs", "mmdc", "plantuml"
    boolean supports(String language);     // 例: "mermaid", "plantuml"
    boolean isAvailable();                 // 実行環境で利用可能か
    default int priority() { return 0; }   // 自動選択時の優先度（大きいほど優先）
    default String cacheKey() { return null; } // 描画結果のキャッシュキー（null = キャッシュしない）
    default void prepare() { }             // 描画の準備（エンジンの読み込みなど）をバックグラウンドで開始
    RenderedDiagram render(DiagramRequest request) throws DiagramRenderException;
}
```

- `java.util.ServiceLoader` で検出する（`META-INF/services/io.github.naofum.md2doc4j.spi.DiagramRenderer`）。
- 選択: 明示指定（`--diagram-renderer`）があればそれだけを使う。なければ図の言語ごとに、対応していて利用可能なもののうち `priority()` が高いものを使う（`LanguageRoutingRenderer`。Mermaid と PlantUML の混在。D-043）。利用可否の確認は、その言語の図が文書にあるときだけ行う。
- 描画失敗時は警告を出し、元のコードをコードブロックとして出力する（変換自体は止めない。`strict` 指定時のみ例外）。
- 結果は PNG（必須）と SVG（任意）。SVG がある場合は Word 2016 以降向けに `asvg:svgBlip` 拡張で埋め込み、PNG をフォールバックとする。
- 描画結果は描画エンジンごとに `CachingDiagramRenderer` がキャッシュする（既定はメモリ、`Md2Docx.DiagramCache.directory(dir)` でディレクトリ）。
- 文書に未キャッシュの図があれば、変換の最初に、その図の描画エンジンだけ `prepare()` を呼び、本文の生成と並行してエンジンを読み込む。

| 言語 | 描画エンジン | 優先度 | 必要なもの |
|---|---|---|---|
| `mermaid` | `graaljs`（md2doc4j-mermaid-graaljs） | 100 | Java 21 以降 |
| `mermaid` | `mmdc`（md2doc4j-mermaid-cli） | 10 | Node.js、mermaid-cli、ヘッドレスブラウザ |
| `plantuml` / `puml` | `plantuml`（md2doc4j-plantuml） | 0 | `plantuml-asl` の jar（Java 17 以降）。レイアウトは Smetana（D-042） |

## 5. テンプレートとスタイル

### 5.1 テンプレートの扱い

| 種類 | 処理 |
|---|---|
| `.docx` | 本文（`w:body`）の内容を削除し、最後の `w:sectPr`（用紙・余白・ヘッダー/フッター参照）は残す |
| `.dotx` | 上記に加え、本文の Content-Type を `...template.main+xml` から `...document.main+xml` に変換（`TemplateLoader`。拡張子ではなく中身で判定するので、名前を `.docx` に変えた .dotx も扱える） |
| `.dotm` / `.docm` | Content-Type を変換し、マクロ（`vbaProject.bin` と関連）を取り除いて警告する |
| 指定なし | 内蔵テンプレート（A4 縦、`default-styles.xml` のスタイル、`default-numbering.xml` の番号定義）を使用し、YAML の体裁指定を適用 |

### 5.2 スタイル解決（`StyleResolver`）

Markdown 要素ごとに内蔵スタイルの styleId を使い、次の順で文書の Word スタイルに対応付ける。

1. YAML の `styles` で明示されたもの（styleId または表示名）※設定ファイルの読込はフェーズ2
2. 文書内で styleId と種類が一致するもの（例: `Heading1`）
3. 文書内で組み込み名（`w:name`）が一致するもの（例: `heading 1`。日本語版 Word の文書は styleId が `1` でも組み込み名は英語）
4. 見つからない場合は内蔵定義を文書に追加する（`basedOn`・`next` も同じ方法で解決して書き換える）

| Markdown 要素 | 内蔵 styleId | 組み込み名 | 種類 |
|---|---|---|---|
| 見出し 1〜6 | `Heading1`〜`Heading6` | `heading 1`〜`heading 6` | 段落 |
| 段落 | `Normal` | `Normal` | 段落 |
| リストの段落 | `ListParagraph` | `List Paragraph` | 段落（番号は numbering.xml） |
| 引用 | `Quote` | `Quote` | 段落 |
| コードブロック | `SourceCode` | `Source Code` | 段落（独自） |
| インラインコード | `VerbatimChar` | `Verbatim Char` | 文字（独自） |
| リンク | `Hyperlink` | `Hyperlink` | 文字 |
| 画像・図だけの段落 | `Figure` | `Figure` | 段落（独自） |
| 水平線 | `HorizontalRule` | `Horizontal Rule` | 段落（独自） |
| 表 | `TableGrid` | `Table Grid` | 表 |
| 表のセル | `TableText` | `Table Text` | 段落（独自） |
| 表の表題（HTML の `caption`） | `Caption` | `caption` | 段落 |
| 脚注の本文 / 脚注番号 | `FootnoteText` / `FootnoteReference` | `footnote text` / `footnote reference` | 段落 / 文字 |
| `<kbd>` | `KeyboardChar` | `Keyboard Char` | 文字（独自） |
| Alerts | `AlertNote` / `AlertTip` / `AlertImportant` / `AlertWarning` / `AlertCaution` | `Alert Note` など | 段落（独自） |

### 5.3 リストの番号

- 内蔵の抽象番号定義（箇条書き: `•` `◦` `▪`、番号: `1.` `a.` `i.`、1 段 420 twip）を文書の numbering.xml に追加する。
- 箇条書きは 1 つの番号インスタンスを共有し、番号付きリストは Markdown のリストごとに新しいインスタンス（開始番号を `startOverride` で指定）を作る。
- 項目の 2 つ目以降の段落やコードブロックは番号を付けず、同じ深さに字下げする。

### 5.4 設定ファイル（YAML）

`styles` / `alerts` / `links` / `diagram` / `page` / `fonts` / `toc` / `frontMatter` / `headings` / `cover` は実装済み（例: `samples/md2doc4j.yaml`、`samples/layout.yaml`）。`page` / `fonts` はテンプレートを指定した場合も、書いた項目だけを上書きする。

```yaml
styles:                      # Markdown の要素（別名または内蔵 styleId）→ Word スタイル（styleId または表示名）
  heading1: "heading 1"
  code: "Source Code"
  table: "Grid Table 4 - Accent 1"

alerts:
  labels: { note: 補足, tip: ヒント, important: 重要, warning: 警告, caution: 注意 }

links:
  markdownToDocx: true       # 他の .md への相対リンクを .docx へ

diagram:
  theme: default             # default | neutral | forest | dark | base
  fontFamily: "sans-serif"
  fontSize: 16
  svg: true                  # PNG に加えて SVG（asvg:svgBlip）も埋め込む
  plantuml:                  # PlantUML（md2doc4j-plantuml を追加した場合）
    theme: cerulean          # PlantUML のテーマ（Mermaid の theme とは別）
    fontFamily: Meiryo
    fontSize: 14
    layout: smetana          # smetana（既定、Java 内）| dot（Graphviz）

page:
  size: A4                   # A3 | A4 | A5 | B4 | B5（JIS）| Letter | Legal | "210mm x 297mm"
  orientation: portrait      # portrait | landscape
  margin: { top: 25mm, bottom: 25mm, left: 20mm, right: 20mm }   # または margin: 20mm
  breakBeforeHeading: 1      # 見出し 1 の前で改ページ（0 でしない）
  header: { left: "{title}", right: "{docNumber}" }   # 文字だけなら中央揃え
  footer: "{page} / {pages}"                          # {page} {pages} {today} と Front Matter の値
  differentFirstPage: false  # 1 ページ目にヘッダー・フッターを出さない（cover がある場合の既定は true）

headings:
  numbering: 3               # 見出し 1〜3 に番号（Word のアウトライン番号）
  format: ["%1.", "%1.%2", "%1.%2.%3"]   # 例: "第%1章"

cover:                       # 表紙（表題は Front Matter の title）。cover: true でも可
  subtitle: "{subtitle}"
  lines: ["{author}", "{date}"]

fonts:                       # body | heading（表題と見出し 1〜6）| styles と同じキー（heading1, code など）
  body: { latin: "Calibri", eastAsia: "游明朝", size: 10.5pt }
  heading: { latin: "Calibri Light", eastAsia: "游ゴシック", color: "1F4E79" }
  code: { latin: "Consolas", eastAsia: "ＭＳ ゴシック", size: 9pt }

toc:                         # [TOC] / [[_TOC_]] / <!-- toc --> の位置に TOC フィールド
  title: 目次
  depth: 3
  atStart: false
  updateOnOpen: true

frontMatter:
  properties: true           # title / author / keywords などを文書のプロパティに
  title: false               # title を表題（Title スタイル）として先頭に出力
```

## 6. CLI 案

```
md2doc4j [OPTIONS] <input.md>...
  -o, --output <file|dir>         出力先（複数入力時はディレクトリ）
  -t, --template <file>           .docx / .dotx テンプレート
  -c, --config <file>             YAML 設定ファイル
      --md-links-to-docx          他の .md への相対リンクを .docx へのリンクにする
      --diagram-renderer <name>   graaljs | mmdc | none
      --diagram-cache <dir>       図の描画結果のキャッシュ先
      --strict                    警告をエラーとして扱う
  -h, --help / -V, --version
```

終了コード: 0 = 成功、1 = 変換失敗、2 = 引数誤り。

## 7. Maven プラグイン

```xml
<plugin>
  <groupId>io.github.naofum.md2doc4j</groupId>
  <artifactId>md2doc4j-maven-plugin</artifactId>
  <configuration>
    <sourceDirectory>${project.basedir}/docs</sourceDirectory>
    <includes><include>**/*.md</include></includes>
    <outputDirectory>${project.build.directory}/docx</outputDirectory>
    <template>${project.basedir}/docs/template.dotx</template>
  </configuration>
  <dependencies>   <!-- Java 内の Mermaid 描画（Java 21 以降） -->
    <dependency>
      <groupId>io.github.naofum.md2doc4j</groupId>
      <artifactId>md2doc4j-mermaid-graaljs</artifactId>
    </dependency>
  </dependencies>
</plugin>
```

- プラグイン本体は Java 17 で動くよう、GraalJS 描画エンジンを依存に含めない。利用者がプラグインの `<dependencies>` に追加し、ServiceLoader で検出される。
- 統合テストは `md2doc4j-maven-plugin/src/it`（maven-invoker-plugin）。`graaljs` は Java 21 以降でのみ実行する。
