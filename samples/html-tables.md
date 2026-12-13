# HTML の表のサンプル

## 結合を含む表

<table>
  <caption>表 1: 対応状況</caption>
  <thead>
    <tr><th rowspan="2">機能</th><th colspan="2">対応</th><th rowspan="2">備考</th></tr>
    <tr><th>ライブラリ</th><th>CLI</th></tr>
  </thead>
  <tbody>
    <tr><td>Markdown</td><td align="center">○</td><td align="center">○</td><td>GFM</td></tr>
    <tr><td>Mermaid</td><td colspan="2" align="center">○（Java 21 以降）</td><td>23 種類を確認</td></tr>
    <tr><td rowspan="2">PlantUML</td><td align="center">○</td><td align="center">△</td><td><code>plantuml-asl</code> を <b>lib/</b> に置く</td></tr>
    <tr><td colspan="3" style="background: #fff8c5">Ditaa・ELK は使えない</td></tr>
  </tbody>
</table>

## README によくある表（罫線なし、画像と説明）

<table border="0">
  <tr>
    <td width="30%" align="center"><img src="images/sample.png" alt="サンプル画像" width="120"><br>図 A</td>
    <td valign="top">
      <p><b>md2doc4j</b> は Markdown を Word に変換します。</p>
      <ul>
        <li>テンプレートの体裁</li>
        <li>Mermaid と PlantUML</li>
      </ul>
    </td>
  </tr>
</table>

## 色と入れ子

<table width="80%" align="center">
  <tr bgcolor="#dde7f0"><th>区分</th><th>内容</th></tr>
  <tr>
    <td>入れ子</td>
    <td>
      <table>
        <tr><th>キー</th><th>値</th></tr>
        <tr><td>page.size</td><td>A4</td></tr>
        <tr><td>toc.depth</td><td>3</td></tr>
      </table>
    </td>
  </tr>
  <tr><td bgcolor="lightyellow">コード</td><td><pre>mvn verify</pre></td></tr>
</table>

## セルの中に Markdown を書く（GitHub の README の書き方）

`<td>` の後に空行を入れると、セルの中に Markdown を書けます。

<table>
<tr>
<th width="50%">Markdown</th>
<th>結果</th>
</tr>
<tr>
<td>

**太字**、`コード`、[リンク](https://github.com/naofum/md2doc4j)

1. 番号付き
2. リスト

| 入れ子 | の表 |
|---|---|
| a | b |

</td>
<td>

```mermaid
flowchart LR
  A[Markdown] --> B[Word]
```

> [!NOTE]
> セルの中の Alerts

</td>
</tr>
</table>
