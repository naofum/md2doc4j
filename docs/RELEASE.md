# リリース手順

## 方針

- ライブラリ・Maven プラグインは **Maven Central** だけで公開する（D-046）。座標は `io.github.naofum.md2doc4j:<モジュール>:<version>`。
- CLI の配布 zip は **GitHub Releases** に添付する（Maven Central には上げない）。
- 以前のタグ `0.1.0`〜`0.3.0` は JitPack（`com.github.naofum.md2doc4j`）で配布した。JitPack の成果物は残るが、`0.3.1` 以降は JitPack 向けの設定（`jitpack.yml`、`jitpack-build.sh`）がないため、JitPack では利用できない。

| モジュール | artifactId |
|---|---|
| 変換ライブラリ | `md2doc4j-core` |
| Mermaid（Java 内描画） | `md2doc4j-mermaid-graaljs` |
| Mermaid（mmdc） | `md2doc4j-mermaid-cli` |
| PlantUML | `md2doc4j-plantuml` |
| CLI（jar のみ。配布 zip は GitHub Releases） | `md2doc4j-cli` |
| Maven プラグイン | `md2doc4j-maven-plugin` |
| 親 pom | `md2doc4j-parent` |

## 1. 準備（初回のみ）

1. Sonatype Central Portal（https://central.sonatype.com）で namespace `io.github.naofum` を確認する（済）。
2. GPG 鍵を作り、公開鍵を鍵サーバー（`keyserver.ubuntu.com` など）に登録する（済）。
3. Central Portal の **Generate User Token** でトークンを作り、`~/.m2/settings.xml` に書く。

   ```xml
   <settings>
     <servers>
       <server>
         <id>central</id>
         <username>トークンのユーザー名</username>
         <password>トークンのパスワード</password>
       </server>
     </servers>
   </settings>
   ```

4. リリースする環境に `gpg` を入れ、`gpg --list-secret-keys` で鍵があることを確認する。鍵が複数ある場合は `-Dgpg.keyname=<鍵 ID>` を指定する。パスフレーズの渡し方は「2. リリース」の手順 3 を参照。

## 2. リリース

例として `0.3.1` を公開し、次の開発版を `0.3.2-SNAPSHOT` にする。

1. `main` が最新で、作業中の変更がないことを確認する。
2. version をリリース版にする。

   ```
   mvn -B versions:set -DnewVersion=0.3.1 -DgenerateBackupPoms=false -DprocessAllModules=true
   ```

3. テストを含めてビルドし、署名して Central Portal にアップロードする。

   `maven-gpg-plugin`（3.2 以降）は、Maven をバッチモード（`-B`）で実行すると gpg に `--batch --pinentry-mode error` を渡すため、パスフレーズの入力画面が出ず `gpg: signing failed: No pinentry` で失敗する。次のどちらかでパスフレーズを渡す。

   - 環境変数 `MAVEN_GPG_PASSPHRASE` で渡す（gpg には `--pinentry-mode loopback` で渡される）。PowerShell の例:

     ```
     $env:MAVEN_GPG_PASSPHRASE = [Net.NetworkCredential]::new('', (Read-Host -AsSecureString 'GPG passphrase')).Password
     mvn -B -P release clean deploy
     Remove-Item Env:MAVEN_GPG_PASSPHRASE
     ```

   - 先に gpg-agent にパスフレーズを覚えさせてから実行する（入力画面が出る。既定では最後の利用から 10 分間有効）。

     ```
     echo test | gpg --clearsign | Out-Null
     mvn -B -P release clean deploy
     ```

   `-B` を付けずに実行すると、最初の署名のときに gpg の入力画面が出る（以降は gpg-agent が覚えている）。

   - `release` プロファイル（親 pom）は、`maven-gpg-plugin` で署名し、`central-publishing-maven-plugin` で全モジュールを 1 つの deployment にまとめてアップロードする。
   - アップロード後、Central の検証（`validated`）まで待つ。自動では公開しない（`autoPublish=false`）。
   - アップロードせずに中身だけ確認する場合は `-DskipUpload=true` を付ける（`target/central-publishing/central-bundle.zip` ができる。認証情報は読むので settings.xml の server `central` は必要）。

4. Central Portal の **Deployments** で、`md2doc4j 0.3.1` の内容（7 つのモジュール、各 `.jar`・`-sources.jar`・`-javadoc.jar`・`.pom` と `.asc`）を確認して **Publish** を押す。数十分ほどで https://repo.maven.apache.org/maven2/io/github/naofum/md2doc4j/ に出る。
5. コミットしてタグを付け、push する。

   ```
   git commit -am "md2doc4j 0.3.1"
   git tag 0.3.1          # v を付けない
   git push origin main 0.3.1
   ```

6. 次の開発版にする。

   ```
   mvn -B versions:set -DnewVersion=0.3.2-SNAPSHOT -DgenerateBackupPoms=false -DprocessAllModules=true
   git commit -am "0.3.2-SNAPSHOT"
   git push origin main
   ```

注意:

- Maven Central に上げた版は、削除も上書きもできない。問題があれば新しい版を出す。
- Publish する前なら、Central Portal で deployment を **Drop** して、やり直せる。
- `central-publishing-maven-plugin` は Maven 4 では動かない（既知の問題）。Maven 3.9 を使う（`mvnw` は 3.9.11）。

## 3. CLI の配布 zip

リリースと同じビルドで `md2doc4j-cli/target/md2doc4j-cli-<version>-dist.zip` ができる。GitHub Release（タグ `0.3.1`）に添付する。

- zip の中身: `bin/md2doc4j`、`bin/md2doc4j.cmd`、`lib/md2doc4j-cli.jar`（PlantUML 本体以外をすべて含む jar）、`LICENSE`、`NOTICE`、`README.md`。
- 中身をすべて含む jar（`-all.jar`）と zip は、Maven の成果物として添付しない（`mvn deploy` で Central に上がらない。D-046）。
- PlantUML（`plantuml-asl`。Windows 用 Graphviz の EPL バイナリを含む）は zip に含めない（D-041）。利用者が `lib/` に置く。Release のノートに取得先（Maven Central の `net.sourceforge.plantuml:plantuml-asl`）を書く。

## 4. リリース後のチェックリスト

- [ ] `io.github.naofum.md2doc4j:md2doc4j-core:<version>` が Maven Central から解決できる。
- [ ] Maven プラグインが利用者のプロジェクトで動く（`mvn generate-resources`）。`md2doc4j-mermaid-graaljs` を追加すると PNG と SVG が埋め込まれる。
- [ ] README のバージョン表記を更新する。
- [ ] GitHub Release に変更点と CLI の zip を添付する。
- [ ] `docs/TODO.md` のリリースの項目を更新する。
