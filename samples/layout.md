---
title: md2doc4j 体裁指定のサンプル
subtitle: テンプレートを使わない文書
author: [山田 太郎, 佐藤 花子]
keywords: [Markdown, Word]
date: 2026-12-12
docNumber: DOC-2026-001
---

[TOC]

# はじめに

テンプレートを使わずに、設定ファイルで用紙・余白・文字を指定した文書です。

## 目的

本文の段落。`inline code` と **太字**。

## 範囲

- 項目 1
- 項目 2

# 詳細

## 表

| 項目 | 内容 |
|---|---|
| 用紙 | A4 縦 |
| 余白 | 上下 20mm |

<!-- pagebreak -->

## コード

```java
System.out.println("改ページの後");
```

# まとめ

以上。
