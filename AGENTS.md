# AGENTS.md

## Project Context

- Markdown（GFM）を Word の docx に変換する Java ライブラリ / CLI / Maven プラグイン。
- 計画・設計は `docs/PLAN.md`、`docs/ARCHITECTURE.md`、`docs/DECISIONS.md`、`docs/TODO.md` を参照し、作業後は TODO.md を更新する。
- 設計判断を変更・追加したら DECISIONS.md に記録する。
- Windows 環境では Maven（`mvn`）を使用する。PowerShell は文字化けしやすいので UTF-8 を指定する。

## Rules

- ライセンスは Apache-2.0。依存ライブラリは Apache-2.0 / MIT / BSD / UPL など互換ライセンスに限る（GPL / LGPL は不可）。例外として、PlantUML の Apache-2.0 版が同梱する Windows 用 Graphviz（EPL-1.0）は依存として許容する（DECISIONS.md D-041）。配布物（CLI の zip など）には含めない。
- ソースファイル（Java, js-bundle の .mjs, 起動スクリプト）の先頭には `license-header.txt` のライセンスヘッダーを付ける。新規ファイルは `mvn license:format` で追加できる（`mvn verify` で検査される）。
- core / cli / maven-plugin / mermaid-cli / plantuml は Java 17、mermaid-graaljs は Java 21。
- 公開 API は `io.github.naofum.md2doc4j` と `io.github.naofum.md2doc4j.spi`、内部実装は `...internal` に置く。

## Validation

- `mvn verify` が通ること。
- XML 変更時は整形式を確認する。
