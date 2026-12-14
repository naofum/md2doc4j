# md2doc4j 開発計画

Markdown（GitHub Flavored Markdown）を Word の `.docx` に変換する Java ライブラリ / CLI / Maven プラグイン。

## 1. 目的と要件

| # | 要件 | 備考 |
|---|---|---|
| R1 | Apache License 2.0 で公開する | 依存ライブラリも Apache-2.0 / MIT / BSD / UPL 等の互換ライセンスに限定（GPL / LGPL は不可） |
| R2 | Word テンプレートを指定して体裁を整える | `.docx` に加え `.dotx` も対応 |
| R3 | テンプレートなしでも体裁を指定できる | YAML でフォント・サイズ・余白・色などを指定（順次対応） |
| R4 | Mermaid 図を描画して埋め込む | 既定は Java 内で完結（外部サーバー不要）。描画エンジンは差し替え可能 |
| R5 | GitHub スタイル（GFM）に対応する | 表、タスクリスト、取り消し線、自動リンク、脚注、Alerts (`> [!NOTE]`) |
| R6 | CLI・ライブラリ・Maven プラグインの3形態で提供する | |
| R7 | Java 17 以降で動作する | Mermaid（GraalJS）モジュールは Java 21 以降（DECISIONS.md D-004） |

## 2. 参考にした既存ソフトウェア

| 名称 | ライセンス | 評価 |
|---|---|---|
| [miku-md2docx-java](https://github.com/igapyon/miku-md2docx-java) | Apache-2.0 | テンプレート再利用はあるが Mermaid 非対応。独自 Office コアを同梱しており拡張しにくい |
| [mermaid-java](https://github.com/aresstack/mermaid-java) | MIT | GraalJS + mermaid.js + Batik で Java 内完結の描画を実現。ただし GraalJS 21.2.0（Java 8 向けの旧版）に依存し、beta 段階 |
| Pandoc | GPL | 高機能だがライセンス要件を満たさない |

## 3. 技術スタック

| 用途 | 採用 | ライセンス |
|---|---|---|
| Markdown 解析 | commonmark-java 0.33 + GFM 拡張 | BSD-2-Clause |
| docx 生成 | Apache POI (XWPF) 6.0 | Apache-2.0 |
| CLI | picocli 4.7 | Apache-2.0 |
| 設定ファイル | SnakeYAML Engine 3.x | Apache-2.0 |
| Mermaid 描画 | GraalJS (community) 25.0 LTS + mermaid 12（dagre レイアウト） + linkedom + Apache Batik 1.20 | UPL / MIT / ISC / Apache-2.0 |
| テスト | JUnit Jupiter, AssertJ | EPL-2.0 / Apache-2.0（テストのみ） |
| ビルド | Maven（マルチモジュール） | |

## 4. フェーズ計画

各フェーズの詳細タスクは [TODO.md](TODO.md) を参照。

| フェーズ | 内容 | 完了条件 |
|---|---|---|
| **0. スパイク（検証）** ✅ | GraalJS 25 + mermaid.js で flowchart / sequence を SVG/PNG 化できるか検証。DOM 代替（Batik による getBBox 等）の実現方法を確定。GraalJS のライセンス（`js` / `js-community`）を確定 | 2 種類の図を Java 内で PNG 化できる。採否と方式を DECISIONS.md に記録（→ 7種類で成功、[SPIKE-MERMAID.md](SPIKE-MERMAID.md)） |
| **1. 最小版** ✅ | 見出し・段落・強調・インラインコード・リスト・引用・コードブロック・リンク・画像・水平線を内蔵テンプレートで docx 化。CLI 雛形 | サンプル Markdown が Word / LibreOffice で崩れずに開ける（→ 表・タスクリスト・テンプレートのスタイル解決も前倒しで実装） |
| **2. GFM + docx テンプレート** ✅ | 表・タスクリスト・取り消し線・脚注・Alerts。スタイル割当（styleId / 表示名の両対応）。番号付きリスト（numbering.xml）。画像の本文幅への縮小 | 日本語版 Word で作成したテンプレートで見出し・表・リストが正しいスタイルになる |
| **3. Mermaid** ✅ | GraalJS 描画モジュール（PNG + SVG 埋め込み）、キャッシュ、タイムアウト、失敗時はコード表示へフォールバック。mmdc（mermaid-cli）による差し替え実装 | 主要な図（flowchart, sequence, class, state, er, gantt, pie）が埋め込まれる |
| **4. dotx + Maven プラグイン** ✅ | `.dotx` テンプレート読込（Content-Type 変換）。Maven プラグイン `md2doc4j:convert`（複数ファイル一括） | `mvn md2doc4j:convert` で docs 配下を一括変換できる |
| **5. テンプレートなしの体裁指定** ✅ | YAML による体裁指定、目次（TOC フィールド）、Front Matter → 文書プロパティ | テンプレートなしで社内文書風の体裁を指定できる |
| **リリース** | Maven Central（マルチモジュール、Maven プラグイン）と GitHub Releases（CLI の zip）。`0.3.0` までは JitPack | `io.github.naofum.md2doc4j` の座標でライブラリ・プラグインを、GitHub Releases で CLI を配布できる（[RELEASE.md](RELEASE.md)） |

## 5. 主なリスクと対策

| リスク | 影響 | 対策 |
|---|---|---|
| mermaid.js がブラウザ DOM（getBBox / getComputedTextLength 等）を要求する | Mermaid を Java 内で描画できない | **解消**: linkedom と自前の代替 API で主要7種類を描画できた（SPIKE-MERMAID.md） |
| Java 内描画が遅い（通常の JDK では GraalJS がインタプリタ実行） | 初回 5〜14 秒、図ごとに最大 2 秒程度 | **改善済み**: 読み込み約 4 秒、CLI で図 1 つ約 4 秒、キャッシュで再描画なし（PERFORMANCE.md） |
| GraalJS が大きい（数十 MB）・初回描画が遅い | 配布サイズ・CLI 起動時間 | Mermaid を別モジュール化し任意依存にする。Context の再利用、描画結果のキャッシュ |
| GraalJS 25.x は JDK 21 以降が必要 | Java 17 環境で Mermaid が使えない | core / cli / plugin は Java 17、mermaid-graaljs のみ Java 21 とする。Java 17 では mmdc を使用 |
| 日本語版 Word のスタイル ID（例: 見出し1 が `1`） | テンプレートのスタイルが当たらない | styleId・表示名・英語の組込み名の順で解決し、YAML で上書き可能にする |
| 番号付きリストと numbering.xml の整合 | 番号が続く・崩れる | テンプレートの抽象番号定義を探索・再利用し、リストごとに num インスタンスを発行 |
| 依存ライブラリのライセンス混入 | R1 違反 | ライセンスチェック（license-maven-plugin 等）を CI に組み込む |

## 6. テスト方針

- **単体テスト**: Markdown 要素ごとに docx を生成し、`word/document.xml` 等を XPath で検証する。
- **ゴールデンテスト**: `testdata/` の Markdown を変換し、正規化した XML を正解ファイルと比較する。
- **目視確認（任意）**: LibreOffice の headless 変換で PDF 化し、確認用に出力する。
- **Mermaid**: 描画エンジンが利用可能な環境でのみ実行するテスト（JUnit の条件付き実行）。
