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

def docx = new File(basedir, 'target/docx/diagram.docx')
assert docx.isFile()

def media = new ZipFile(docx).withCloseable { zip -> zip.entries().collect { it.name }.findAll { it.startsWith('word/media/') } }
assert media.any { it.endsWith('.png') }
assert media.any { it.endsWith('.svg') }

// 描画結果はキャッシュされる
def cache = new File(basedir, 'target/md2doc4j-cache')
assert cache.isDirectory() && cache.listFiles().length > 0

return true
