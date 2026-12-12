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
package io.github.naofum.md2doc4j.maven;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConvertMojoTest {

    @Test
    void convertsMatchingFilesKeepingDirectoryStructure(@TempDir Path dir) throws Exception {
        Path docs = Files.createDirectories(dir.resolve("docs/sub"));
        Files.writeString(dir.resolve("docs/index.md"), "# Index\n");
        Files.writeString(docs.resolve("page.md"), "# Page\n");
        Files.writeString(docs.resolve("draft.md"), "# Draft\n");
        Files.writeString(docs.resolve("note.txt"), "not markdown");

        ConvertMojo mojo = new ConvertMojo();
        mojo.sourceDirectory = dir.resolve("docs").toFile();
        mojo.outputDirectory = dir.resolve("out").toFile();
        mojo.excludes = List.of("**/draft.md");
        mojo.diagramRenderer = "none";
        mojo.execute();

        assertThat(dir.resolve("out/index.docx")).isRegularFile();
        assertThat(dir.resolve("out/sub/page.docx")).isRegularFile();
        assertThat(dir.resolve("out/sub/draft.docx")).doesNotExist();
        assertThat(dir.resolve("out/sub/note.docx")).doesNotExist();
    }
}
