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
package io.github.naofum.md2doc4j.plantuml;

import java.util.regex.Pattern;

/**
 * PlantUML の SVG を、docx に埋め込む SVG にする。
 *
 * <ul>
 *   <li>PlantUML の処理命令（{@code <?plantuml ...?>}、{@code <?plantuml-src ...?>}）を取り除く。
 *       図のソースを文書に残さないため（メタデータの出力は止めているが、念のため）</li>
 * </ul>
 */
final class PlantUmlSvg {

    private static final Pattern PROCESSING_INSTRUCTION = Pattern.compile("<\\?plantuml[^?]*\\?>");

    private PlantUmlSvg() {
    }

    static String forWord(String svg) {
        return PROCESSING_INSTRUCTION.matcher(svg).replaceAll("");
    }
}
