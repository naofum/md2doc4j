# リリース手順

## 現在の状態

- **JitPack**: 対応済み（このリポジトリの `jitpack.yml` / `jitpack-build.sh`）。タグを push すると JitPack がビルドして配布する。
- **Maven Central**: 準備中（[Maven Central](#maven-central準備中) の項目を参照）。
- CLI の配布 zip は GitHub Releases に添付する。

### JitPack で使うときの座標

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>
```

| モジュール | groupId | artifactId |
|---|---|---|
| 変換ライブラリ | `com.github.naofum.md2doc4j` | `md2doc4j-core` |
| Mermaid（Java 内描画） | `com.github.naofum.md2doc4j` | `md2doc4j-mermaid-graaljs` |
| Mermaid（mmdc） | `com.github.naofum.md2doc4j` | `md2doc4j-mermaid-cli` |
| PlantUML | `com.github.naofum.md2doc4j` | `md2doc4j-plantuml` |
| CLI | `com.github.naofum.md2doc4j` | `md2doc4j-cli` |
| Maven プラグイン | `com.github.naofum.md2doc4j` | `md2doc4j-maven-plugin` |

version はタグ名（例 `0.1.0`）、コミットのハッシュ、`master-SNAPSHOT` のいずれか。

## 1. リポジトリの準備（初回のみ）

1. GitHub に `naofum/md2doc4j` を作る（公開リポジトリ）。
2. このディレクトリで Git を初期化して push する。

   ```
   git init -b main
   git add .
   git commit -m "md2doc4j 0.1.0"
   git remote add origin https://github.com/naofum/md2doc4j.git
   git push -u origin main
   ```

3. コミットに含めてはいけないもの（`.gitignore` で除外済み）: `target/`、`node_modules/`、`chrome-headless-shell/`。
   Mermaid のバンドル（`md2doc4j-mermaid-graaljs/src/main/resources/...` の `.mjs`）は**コミットする**（D-013。ビルドに Node.js を不要にするため）。
4. `.gitattributes` で `mvnw` と `jitpack-build.sh` は LF に固定している（Windows でコミットしても JitPack の Linux で動く）。

## 2. バージョンとタグ

pom の version は `0.1.0-SNAPSHOT` のままでよい。JitPack は**タグ名**を成果物の version にする（`jitpack-build.sh` がビルド時に書き換える）。

```
git tag 0.1.0          # v を付けない（Maven Central の version と揃える）
git push origin 0.1.0
```

- タグ名に `v` を付けると、利用者の version も `v0.1.0` になる。
- 公開後はタグを打ち直さず、修正版は新しいタグ（`0.1.1`）にする。JitPack の成果物は 7 日後に固定される。

## 3. JitPack でビルドする

1. https://jitpack.io で `https://github.com/naofum/md2doc4j` を Look up する。
2. タグ `0.1.0` の **Build**（初回は Play ボタン）を押す。
3. ログ: `https://jitpack.io/com/github/naofum/md2doc4j/0.1.0/build.log`
4. 成功すると各モジュールの jar・sources・javadoc・pom が配布される（6 モジュール + parent）。

   ```
   ~/.m2/repository/com/github/naofum/md2doc4j/md2doc4j-core/0.1.0/
       md2doc4j-core-0.1.0.jar
       md2doc4j-core-0.1.0-sources.jar
       md2doc4j-core-0.1.0-javadoc.jar
       md2doc4j-core-0.1.0.pom
   ...
   ```

5. JitPack のバッジを README に追加する場合:

   ```markdown
   [![Release](https://jitpack.io/v/naofum/md2doc4j.svg)](https://jitpack.io/#naofum/md2doc4j)
   ```

### JitPack でのビルドの仕組み

- `jitpack.yml` で JDK 21（`openjdk21`）と `sh ./jitpack-build.sh` を指定する。`md2doc4j-mermaid-graaljs` は Java 21 でビルドする必要がある（D-004）。
- `jitpack-build.sh` は次の順で実行する。
  1. すべての pom の groupId を `com.github.naofum.md2doc4j` に置き換える（JitPack のマルチモジュールの groupId に合わせる）。
  2. `versions:set` で version をタグ名に置き換える。
  3. `./mvnw install -DskipTests`（Maven Wrapper 3.9.11。JitPack の Maven の版に依存しない）。
- Maven プラグインは `META-INF/maven/plugin.xml` に groupId・version を埋め込むため、置き換えがないと利用者の `<plugin>` 指定と一致せず読み込めない（D-040）。プラグインの統合テスト用の `extraArtifact` も `${project.groupId}` を使う。
- テストは実行しない（JitPack の時間制限と、GraalJS の描画テストが重いため）。**リリース前に手元で `mvn verify` を実行する**。

## 4. リリース前の確認（JitPack と同じ条件での再現）

Linux・JDK 21・Maven 3.9.11 で、JitPack と同じ環境変数を設定してビルドする。Docker を使う場合:

```
docker run --rm -v "%cd%":/w -w /w ^
  -e GROUP=com.github.naofum -e ARTIFACT=md2doc4j -e VERSION=0.1.0 ^
  maven:3.9-eclipse-temurin-21 sh jitpack-build.sh
```

- 成果物が `~/.m2/repository/com/github/naofum/md2doc4j/` に入ることを確認する。
- 利用者側の確認: JitPack の座標で依存・プラグインを指定した小さなプロジェクトを作り、`mvn generate-resources` で docx ができること、`md2doc4j-mermaid-graaljs` を追加すると PNG と SVG が埋め込まれることを確認する。

  ```xml
  <plugin>
    <groupId>com.github.naofum.md2doc4j</groupId>
    <artifactId>md2doc4j-maven-plugin</artifactId>
    <version>0.1.0</version>
  </plugin>
  ```

## 5. CLI の配布 zip

タグと同じコミットで作り、GitHub Release に添付する。

```
mvn -B clean package -DskipTests
# md2doc4j-cli/target/md2doc4j-cli-0.1.0-SNAPSHOT-dist.zip
```

- zip の中身: `bin/md2doc4j`、`bin/md2doc4j.cmd`、`lib/md2doc4j-cli.jar`（PlantUML 本体以外すべて同梱）、`LICENSE`、`NOTICE`、`README.md`。
- PlantUML（`plantuml-asl`、Windows 用 Graphviz の EPL バイナリを含む）は zip に含めない（D-041）。利用者が `lib/` に置く。Release のノートに取得先（Maven Central の `net.sourceforge.plantuml:plantuml-asl`）を書く。
- zip のファイル名の version は pom のもの（`0.1.0-SNAPSHOT`）になる。リリース用は `-Drevision` などで揃えるか、タグ名にリネームする（今後、配布用プロファイルを追加する）。

## 6. Maven Central（準備中）

JitPack で配布を始めた後、Maven Central にも公開する。現在の pom は Central の必須項目（name / description / url / licenses / developers / scm）を満たし、sources・javadoc jar も生成する。残っている作業:

- [ ] Sonatype Central Portal のアカウントを作り、namespace `io.github.naofum` を GitHub の `naofum` で所有確認する。
- [ ] GPG 鍵を作り、`maven-gpg-plugin` で署名する（`mvn verify` では署名しない。リリース用プロファイル）。
- [ ] `central-publishing-maven-plugin`（または `nexus-staging-maven-plugin`）でアップロードするリリース用プロファイルを追加する。
- [ ] リリース用の version（`0.1.0`。SNAPSHOT でない）で `mvn deploy -P release` を実行する手順を決める。
- [ ] GitHub Actions でタグ push 時に `mvn verify` とリリース（JitPack は自動、Central は手動または CI）を行う。

Central に公開するときの座標は JitPack と別になる（JitPack が groupId を書き換えるため）。

```
io.github.naofum.md2doc4j:md2doc4j-core:0.1.0
```

## 7. リリース後のチェックリスト

- [ ] JitPack のビルドが成功し、`com.github.naofum.md2doc4j:md2doc4j-core:0.1.0` が解決できる。
- [ ] Maven プラグインが利用者のプロジェクトで動く（`mvn generate-resources`）。
- [ ] README のバージョン表記と入手方法を更新する。
- [ ] GitHub Release に変更点と CLI の zip を添付する。
- [ ] `docs/TODO.md` のリリースの項目を更新する。

## 注意点

- JitPack のビルドは初回に数分かかる（依存のダウンロードを含む）。この環境（Linux、JDK 21）では 47 秒だった。
- mmdc は JitPack の環境にないため、`md2doc4j-mermaid-cli` の実描画テストはスキップされる（`-DskipTests` なので実行されない）。
- JitPack は `master-SNAPSHOT` でブランチの最新コミットもビルドできる。公開前の確認に使えるが、利用者にはタグを案内する。
- リポジトリを公開した後、JitPack のビルドログに環境情報（Java・Maven の版）が出る。失敗したらログの `BUILD FAILURE` の前後を確認する。
