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
package io.github.naofum.md2doc4j.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class Md2DocxCommandTest {

    @Test
    void convertsSingleFile(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("sample.md");
        Files.writeString(input, "# Hello\n\nWorld\n");
        Path output = dir.resolve("out/sample.docx");

        int exit = Md2DocxCommand.execute(input.toString(), "-o", output.toString(), "--diagram-renderer", "none");

        assertThat(exit).isEqualTo(Md2DocxCommand.EXIT_OK);
        assertThat(output).isRegularFile();
    }

    @Test
    void defaultsOutputToInputDirectory(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("readme.md");
        Files.writeString(input, "text\n");

        int exit = Md2DocxCommand.execute(input.toString(), "--diagram-renderer", "none");

        assertThat(exit).isEqualTo(Md2DocxCommand.EXIT_OK);
        assertThat(dir.resolve("readme.docx")).isRegularFile();
    }

    @Test
    void returnsUsageErrorWithoutInput() {
        assertThat(Md2DocxCommand.execute()).isEqualTo(Md2DocxCommand.EXIT_USAGE);
    }

    @Test
    void appliesConfigFile(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("a.md");
        Files.writeString(input, "> [!NOTE]\n> x\n");
        Path config = dir.resolve("md2doc4j.yaml");
        Files.writeString(config, "alerts:\n  labels:\n    note: 注記\n");
        Path output = dir.resolve("a.docx");

        int exit = Md2DocxCommand.execute(input.toString(), "-o", output.toString(), "-c", config.toString(),
                "--diagram-renderer", "none");

        assertThat(exit).isEqualTo(Md2DocxCommand.EXIT_OK);
        try (var doc = new org.apache.poi.xwpf.usermodel.XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getParagraphs().get(0).getText()).isEqualTo("注記");
        }
    }

    @Test
    void invalidConfigIsUsageError(@TempDir Path dir) throws Exception {
        Path input = dir.resolve("a.md");
        Files.writeString(input, "x\n");
        Path config = dir.resolve("bad.yaml");
        Files.writeString(config, "styles: [1, 2]\n");

        assertThat(Md2DocxCommand.execute(input.toString(), "-c", config.toString())).isEqualTo(Md2DocxCommand.EXIT_USAGE);
    }

    @Test
    void returnsFailureForMissingInput(@TempDir Path dir) {
        int exit = Md2DocxCommand.execute(dir.resolve("missing.md").toString(), "--diagram-renderer", "none");

        assertThat(exit).isEqualTo(Md2DocxCommand.EXIT_FAILURE);
    }
}
