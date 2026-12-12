# GFM の拡張と HTML

## 脚注

本文に脚注を付けます[^1]。同じ文に二つ目の脚注[^note]。

[^1]: 一つ目の脚注です。
[^note]: **二つ目**の脚注です。[リンク](https://example.com/)も使えます。

## Alerts

> [!NOTE]
> 補足の情報です。

> [!TIP]
> 便利な使い方です。

> [!IMPORTANT]
> 重要な情報です。

> [!WARNING]
> 注意が必要です。

> [!CAUTION]
> 危険な操作です。

## HTML

H<sub>2</sub>O と E = mc<sup>2</sup>。<kbd>Ctrl</kbd> + <kbd>C</kbd> でコピー。
<b>太字</b>、<i>斜体</i>、<u>下線</u>、<del>削除</del>、<mark>強調表示</mark>。
<a href="https://github.com/naofum/md2doc4j">HTML のリンク</a>

<details>
<summary>クリックで開く</summary>

折りたたまれた中身です。

- 項目 A
- 項目 B

</details>

<div align="right">右寄せの段落</div>

<ul>
  <li>HTML のリスト 1</li>
  <li>HTML のリスト 2</li>
</ul>

## 表の列幅

| ID | 名前 | 説明 |
|---:|------|------|
| 1 | md2doc4j | Markdown（GitHub Flavored Markdown）を Word の docx に変換する Java ライブラリです。 |
| 2 | GraalJS | Mermaid の描画に使います。 |
