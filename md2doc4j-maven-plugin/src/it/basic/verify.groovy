/*
 * Copyright 2026 Naofumi Fukue
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import java.util.zip.ZipFile

def out = new File(basedir, 'target/docx')
def read = { File docx, String entry ->
    new ZipFile(docx).withCloseable { zip ->
        def e = zip.getEntry(entry)
        e == null ? null : zip.getInputStream(e).getText('UTF-8')
    }
}

def index = new File(out, 'index.docx')
def usage = new File(out, 'guide/usage.docx')
assert index.isFile()
assert usage.isFile()
assert !new File(out, 'guide/draft-1.docx').exists()

// .dotx のテンプレートから「文書」として出力される
def types = read(index, '[Content_Types].xml')
assert types.contains('application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml')
assert !types.contains('template.main+xml')

// テンプレートのヘッダーが残る
def header = new ZipFile(index).withCloseable { zip ->
    zip.entries().findAll { it.name ==~ /word\/header\d*\.xml/ }.collect { zip.getInputStream(it).getText('UTF-8') }.join()
}
assert header.contains('社外秘')

// 本文はテンプレートの本文ではなく Markdown の内容になる。設定ファイルの見出し（補足）も使われる
def document = read(index, 'word/document.xml')
assert document.contains('目次')
assert !document.contains('テンプレートの本文')
assert document.contains('補足')

// .md へのリンクは .docx へのリンクになる（Maven プラグインの既定）
assert read(index, 'word/_rels/document.xml.rels').contains('guide/usage.docx')
assert read(usage, 'word/_rels/document.xml.rels').contains('../index.docx')

return true
