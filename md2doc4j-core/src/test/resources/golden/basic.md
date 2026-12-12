# md2doc4j の基本要素

本文の段落です。**太字**、*斜体*、~~取り消し線~~、`インラインコード`、
改行は日本語の間では空白になりません。English words
are joined with a space.<br>HTML の改行タグも使えます。

## 目次へのリンク

- [外部リンク](https://example.com/)
- [見出しへのリンク](#コードブロック)
- 自動リンク: https://github.com/naofum/md2doc4j

## リスト

1. 手順 1
2. 手順 2
   - 入れ子の箇条書き
     1. さらに入れ子の番号
3. 手順 3

   続きの段落

- [ ] 未完了のタスク
- [x] 完了したタスク

## 引用

> 引用文です。
>
> > 入れ子の引用

## コードブロック

```java
public class Hello {
	public static void main(String[] args) {
		System.out.println("Hello, md2doc4j!");
	}
}
```

    インデントによるコードブロック

## 表

| 項目 | 数量 | 備考 |
|:-----|-----:|:----:|
| りんご | 3 | **国産** |
| みかん | 12 | `code` |

---

### 見出し 3

#### 見出し 4

##### 見出し 5

###### 見出し 6
