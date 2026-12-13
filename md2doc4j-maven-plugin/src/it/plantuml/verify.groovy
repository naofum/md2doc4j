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

def docx = new File(basedir, 'target/docx/uml.docx')
assert docx.isFile()

def media = new ZipFile(docx).withCloseable { zip -> zip.entries().collect { it.name }.findAll { it.startsWith('word/media/') } }
// 2 つの図それぞれに PNG と SVG
assert media.count { it.endsWith('.png') } == 2
assert media.count { it.endsWith('.svg') } == 2

// SVG に図のソースを埋め込まない
def svgs = new ZipFile(docx).withCloseable { zip ->
    zip.entries().findAll { it.name.endsWith('.svg') }.collect { zip.getInputStream(it).getText('UTF-8') }
}
assert svgs.every { !it.contains('plantuml-src') }
assert svgs.any { it.contains('利用者') }

return true
