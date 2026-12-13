# md2doc4j

Markdown（GitHub Flavored Markdown）を Word の `.docx` に変換する Java ライブラリ / CLI / Maven プラグインです。

> **開発中**: フェーズ5（テンプレートなしの体裁指定）まで完了しました。見出し・段落・強調・リスト・タスクリスト・引用・コード・リンク・画像・表・脚注・Alerts・HTML の一部（HTML の表はセルの結合・入れ子、GitHub と同じくセルの中の Markdown にも対応。例: [samples/html-tables.md](samples/html-tables.md)）・Mermaid 図（23 種類を確認）・PlantUML 図（Apache-2.0 版を使用）を変換でき、図は Word ではベクター表示になります。YAML でスタイルや図のテーマを指定できます。テンプレートは `.docx` / `.dotx` に対応し、Maven プラグインでディレクトリ単位の一括変換ができます。テンプレートがなくても、設定ファイルで用紙・余白・フォント・見出しの色と番号、ヘッダー・フッター（ページ番号）、表紙、目次、改ページを指定でき、Front Matter は文書のプロパティになります（例: [samples/layout.md](samples/layout.md) と [samples/layout.yaml](samples/layout.yaml)）。計画は [docs/PLAN.md](docs/PLAN.md)、進捗は [docs/TODO.md](docs/TODO.md) を参照してください。

## 入手

**JitPack**（GitHub のタグからビルドしたもの）を利用できます。Maven Central への公開は準備中です。

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.naofum.md2doc4j</groupId>
  <artifactId>md2doc4j-core</artifactId>
  <version>0.1.0</version>   <!-- タグ、コミットのハッシュ、master-SNAPSHOT -->
</dependency>
<!-- Mermaid を Java 内で描画する場合（Java 21 以降） -->
<dependency>
  <groupId>com.github.naofum.md2doc4j</groupId>
  <artifactId>md2doc4j-mermaid-graaljs</artifactId>
  <version>0.1.0</version>
</dependency>
<!-- PlantUML を描画する場合（Java 17 以降。PlantUML の Apache-2.0 版 plantuml-asl も入る） -->
<dependency>
  <groupId>com.github.naofum.md2doc4j</groupId>
  <artifactId>md2doc4j-plantuml</artifactId>
  <version>0.1.0</version>
</dependency>
```

- JitPack のマルチモジュールでは groupId が `com.github.ユーザー名.リポジトリ名` になります（Maven プラグインも同じ groupId です）。
- JitPack はタグをビルドするときに、pom の groupId と version を JitPack の座標に書き換えます（`jitpack.yml` と `jitpack-build.sh`）。手元で `mvn install` する場合は `io.github.naofum.md2doc4j` のままです。
- CLI の配布 zip は GitHub Releases に添付します（`mvn package` で `md2doc4j-cli/target/md2doc4j-cli-<version>-dist.zip` ができます）。

## 特長

- Apache License 2.0
- Word テンプレート（`.docx` / `.dotx`）のスタイルで体裁を整える
- テンプレートなしでも YAML で体裁を指定できる
- Mermaid 図を Java 内で描画して埋め込む（描画エンジンは差し替え可能）
- PlantUML 図（`plantuml` / `puml`）を Apache-2.0 版の PlantUML で描画して埋め込む。Mermaid と同じ文書に混在できる
- GitHub スタイル: 表、タスクリスト、取り消し線、自動リンク、脚注、Alerts

## 動作環境

- Java 17 以降（Mermaid の Java 内描画モジュールは Java 21 以降。Java 17 では mermaid-cli `mmdc` を導入すると Mermaid を描画できる）
- Maven 3.9 以降（ビルド時）
- Linux などで図に日本語を使う場合は、日本語フォントを導入し、設定ファイルの `diagram.fontFamily` で指定する

### mermaid-cli（mmdc）を使う場合

```
npm install -g @mermaid-js/mermaid-cli
npx puppeteer browsers install chrome-headless-shell     # ヘッドレスブラウザ
```

ブラウザを別の場所に置いた場合や、mmdc が期待する版と異なる場合は、実行ファイルを指定します。

```
set MD2DOC4J_MMDC_BROWSER=C:\path\to\chrome-headless-shell.exe      (または -Dmd2doc4j.mmdc.browser=...)
set JAVA_OPTS=-XX:TieredStopAtLevel=1 -Dmd2doc4j.mmdc.command=C:\path\to\mmdc.cmd   (mmdc が PATH にない場合)
bin\md2doc4j.cmd README.md --diagram-renderer mmdc
```

### PlantUML を使う場合

````markdown
```plantuml
actor 利用者
利用者 -> システム: ログイン
```
````

- **ライブラリ・Maven プラグイン**: `md2doc4j-plantuml` を依存に追加します（PlantUML の Apache-2.0 版 `net.sourceforge.plantuml:plantuml-asl` が推移的に入ります）。
- **CLI**: PlantUML 本体は同梱していません。[Maven Central の plantuml-asl](https://repo1.maven.org/maven2/net/sourceforge/plantuml/plantuml-asl/) から `plantuml-asl-<version>.jar` を取得し、`lib/` に置いてください（起動スクリプトは `lib/` のすべての jar を読み込みます）。
- `@startuml` がなければ自動で補います。`@startmindmap`・`@startgantt`・`@startjson` なども使えます。
- レイアウトは Java 内の Smetana を使うため、Graphviz のインストールは不要です（`diagram.plantuml.layout: dot` で Graphviz を使えます）。
- Apache-2.0 版では Ditaa と ELK レイアウトは使えません。
- 図のソースは docx に埋め込みません（SVG のメタデータを出さない）。
- `plantuml-asl` には Windows 用の Graphviz（EPL-1.0）が同梱されています。dot のレイアウトを選んだ場合にだけ使われます（docs/DECISIONS.md D-041）。
- `!include` などの制限は PlantUML のセキュリティ設定（JVM 全体）で行います。例: `-DPLANTUML_SECURITY_PROFILE=SANDBOX`。

```yaml
diagram:
  plantuml:
    theme: cerulean        # PlantUML のテーマ（Mermaid の diagram.theme とは別）
    fontFamily: Meiryo
    fontSize: 14
    layout: smetana        # smetana（既定）/ dot
```

## 使い方

### CLI

配布 zip（`md2doc4j-cli/target/md2doc4j-cli-<version>-dist.zip`）を展開して使います。

```
bin/md2doc4j README.md -o README.docx --template template.dotx
bin\md2doc4j.cmd README.md -o README.docx          (Windows)
```

主なオプション: `-o/--output`、`-t/--template`、`-c/--config`（YAML 設定。例: [samples/md2doc4j.yaml](samples/md2doc4j.yaml)）、`--md-links-to-docx`、`--diagram-renderer graaljs|mmdc|plantuml|none`（既定は図の言語ごとに自動選択）、`--diagram-cache <dir>`、`--strict`。
終了コードは 0 = 成功、1 = 変換失敗、2 = 引数誤り。

起動スクリプトは Mermaid の描画を速くするため `-XX:TieredStopAtLevel=1` を指定します（`JAVA_OPTS` で変更可）。また `lib/` のすべての jar をクラスパスに含めます（PlantUML の jar を置くため）。
`java -jar lib/md2doc4j-cli.jar ...` でも実行できますが、図を含む文書では遅くなり、`lib/` に置いた PlantUML も読み込まれません（[docs/PERFORMANCE.md](docs/PERFORMANCE.md)）。

### ライブラリ

```java
Md2Docx.builder()
        .template(Path.of("template.docx"))
        .build()
        .convert(Path.of("README.md"), Path.of("README.docx"));
```

依存は [入手](#入手) のとおりです。Mermaid を Java 内で描画するには `md2doc4j-mermaid-graaljs`（Java 21 以降）、PlantUML には `md2doc4j-plantuml` を追加します。追加すると ServiceLoader で検出され、図の言語（`mermaid` / `plantuml`）ごとに自動的に使い分けます。

### Maven プラグイン

`docs/` 以下の Markdown を `target/docx/` に変換します（既定のフェーズは `generate-resources`。`mvn md2doc4j:convert` でも実行可）。

```xml
<plugin>
  <groupId>com.github.naofum.md2doc4j</groupId>
  <artifactId>md2doc4j-maven-plugin</artifactId>
  <version>0.1.0</version>
  <executions>
    <execution>
      <goals><goal>convert</goal></goals>
      <configuration>
        <template>${project.basedir}/template.dotx</template>   <!-- .docx / .dotx -->
        <config>${project.basedir}/md2doc4j.yaml</config>
        <excludes><exclude>**/draft-*.md</exclude></excludes>
      </configuration>
    </execution>
  </executions>
  <!-- Mermaid を Java 内で描画する場合（Maven を Java 21 以降で実行）、PlantUML を描画する場合 -->
  <dependencies>
    <dependency>
      <groupId>com.github.naofum.md2doc4j</groupId>
      <artifactId>md2doc4j-mermaid-graaljs</artifactId>
      <version>0.1.0</version>
    </dependency>
    <dependency>
      <groupId>com.github.naofum.md2doc4j</groupId>
      <artifactId>md2doc4j-plantuml</artifactId>
      <version>0.1.0</version>
    </dependency>
  </dependencies>
</plugin>
```

| パラメーター | プロパティ | 既定値 |
|---|---|---|
| `sourceDirectory` | `md2doc4j.sourceDirectory` | `${project.basedir}/docs` |
| `includes` / `excludes` | | `**/*.md` / なし |
| `outputDirectory` | `md2doc4j.outputDirectory` | `${project.build.directory}/docx` |
| `template` | `md2doc4j.template` | なし（内蔵テンプレート） |
| `config` | `md2doc4j.config` | なし |
| `markdownLinksToDocx` | `md2doc4j.markdownLinksToDocx` | `true` |
| `diagramRenderer` | `md2doc4j.diagramRenderer` | 自動（図の言語ごと。Mermaid は graaljs → mmdc、PlantUML は plantuml） |
| `diagramCacheDirectory` | `md2doc4j.diagramCacheDirectory` | `${project.build.directory}/md2doc4j-cache` |
| `strict` | `md2doc4j.strict` | `false` |
| `skip` | `md2doc4j.skip` | `false` |

- GraalJS を追加しない場合や Java 17 で実行した場合は、mmdc があれば mmdc で描画し、なければ図をコードとして出力して警告します。
- 図が多い場合は `.mvn/jvm.config`（または `MAVEN_OPTS`）に `-XX:TieredStopAtLevel=1` を書くと描画が速くなります（図 1 つのビルドで約 9.6 → 6.4 秒。[docs/PERFORMANCE.md](docs/PERFORMANCE.md)）。描画結果はキャッシュされ、変更のない図は次回描画し直しません。

## ビルド

```
mvn verify        # または ./mvnw verify
```

`mvnw` / `mvnw.cmd`（Maven Wrapper 3.9.11）も同梱しています。リリース手順は [docs/RELEASE.md](docs/RELEASE.md) を参照してください。

## モジュール

| モジュール | 内容 |
|---|---|
| `md2doc4j-core` | 変換ライブラリ本体 |
| `md2doc4j-mermaid-graaljs` | Mermaid 描画（GraalJS、Java 内完結） |
| `md2doc4j-mermaid-cli` | Mermaid 描画（mermaid-cli `mmdc` を利用） |
| `md2doc4j-plantuml` | PlantUML 描画（Apache-2.0 版 `plantuml-asl`、Java 内完結、Java 17 以降） |
| `md2doc4j-cli` | コマンドライン |
| `md2doc4j-maven-plugin` | Maven プラグイン |

## ドキュメント

- [docs/PLAN.md](docs/PLAN.md) 開発計画
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) アーキテクチャ・API・設定ファイル案
- [docs/DECISIONS.md](docs/DECISIONS.md) 設計判断の記録
- [docs/TODO.md](docs/TODO.md) タスク一覧
- [docs/SPIKE-MERMAID.md](docs/SPIKE-MERMAID.md) フェーズ0: Mermaid の Java 内描画の検証結果
- [docs/PERFORMANCE.md](docs/PERFORMANCE.md) Mermaid 描画の速度と改善内容
- [docs/RELEASE.md](docs/RELEASE.md) リリース手順（JitPack・Maven Central）

## ライセンス

[Apache License 2.0](LICENSE)
