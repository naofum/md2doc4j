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
package io.github.naofum.md2doc4j;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.openxml4j.opc.TargetMode;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRelation;
import org.apache.poi.xwpf.usermodel.XWPFStyle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateTest {

    @Test
    void dotxTemplateIsConvertedToDocument(@TempDir Path dir) throws Exception {
        Path dotx = dir.resolve("template.dotx");
        writeTemplate(dotx, XWPFRelation.TEMPLATE.getContentType(), false);

        Path output = convert(dir, dotx);

        assertThat(contentTypes(output)).contains(XWPFRelation.DOCUMENT.getContentType())
                .doesNotContain(XWPFRelation.TEMPLATE.getContentType());
        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(output))) {
            assertThat(doc.getParagraphs()).extracting(XWPFParagraph::getText).containsExactly("見出し");
            assertThat(doc.getStyles().getStyle("MyStyle")).isNotNull();
        }
    }

    @Test
    void templateFormatIsDetectedByContentNotExtension(@TempDir Path dir) throws Exception {
        Path renamed = dir.resolve("template.docx");
        writeTemplate(renamed, XWPFRelation.TEMPLATE.getContentType(), false);

        Path output = convert(dir, renamed);

        assertThat(contentTypes(output)).contains(XWPFRelation.DOCUMENT.getContentType());
    }

    @Test
    void macrosAreRemovedFromDotm(@TempDir Path dir) throws Exception {
        Path dotm = dir.resolve("template.dotm");
        writeTemplate(dotm, XWPFRelation.MACRO_TEMPLATE_DOCUMENT.getContentType(), true);
        Path output = dir.resolve("out.docx");
        Path input = dir.resolve("in.md");
        Files.writeString(input, "# 見出し\n");

        ConversionResult result = Md2Docx.builder().template(dotm).diagramRenderer(Md2Docx.RENDERER_NONE).build()
                .convert(input, output);

        assertThat(result.warnings()).singleElement().asString().contains("Macros");
        String types = contentTypes(output);
        assertThat(types).contains(XWPFRelation.DOCUMENT.getContentType()).doesNotContain("vbaProject");
        try (ZipFile zip = new ZipFile(output.toFile())) {
            assertThat(zip.getEntry("word/vbaProject.bin")).isNull();
            String rels = new String(zip.getInputStream(zip.getEntry("word/_rels/document.xml.rels")).readAllBytes());
            assertThat(rels).doesNotContain("vbaProject");
        }
    }

    @Test
    void rejectsNonWordFiles(@TempDir Path dir) throws Exception {
        Path bogus = dir.resolve("bogus.dotx");
        Files.writeString(bogus, "not a zip");

        assertThatThrownBy(() -> convert(dir, bogus)).hasMessageContaining("Not a Word document or template");
    }

    private static Path convert(Path dir, Path template) throws Exception {
        Path input = dir.resolve("in.md");
        Files.writeString(input, "# 見出し\n");
        Path output = dir.resolve("out.docx");
        Md2Docx.builder().template(template).diagramRenderer(Md2Docx.RENDERER_NONE).build().convert(input, output);
        return output;
    }

    /** スタイル MyStyle と本文 1 段落を持つ文書を作り、本文の Content-Type を変えて保存する。 */
    private static void writeTemplate(Path path, String contentType, boolean withMacro) throws Exception {
        Path docx = path.resolveSibling("base-" + path.getFileName() + ".docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFStyle style = new XWPFStyle(org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle.Factory
                    .newInstance());
            style.setStyleId("MyStyle");
            doc.createStyles().addStyle(style);
            doc.createParagraph().createRun().setText("テンプレートの本文");
            try (OutputStream out = Files.newOutputStream(docx)) {
                doc.write(out);
            }
        }
        try (OPCPackage pkg = OPCPackage.open(docx.toFile())) {
            pkg.replaceContentType(XWPFRelation.DOCUMENT.getContentType(), contentType);
            if (withMacro) {
                PackagePart main = pkg.getPartsByContentType(contentType).get(0);
                PackagePart vba = pkg.createPart(PackagingURIHelper.createPartName("/word/vbaProject.bin"),
                        "application/vnd.ms-office.vbaProject");
                try (OutputStream out = vba.getOutputStream()) {
                    out.write(new byte[] {1, 2, 3});
                }
                main.addRelationship(vba.getPartName(), TargetMode.INTERNAL,
                        "http://schemas.microsoft.com/office/2006/relationships/vbaProject");
            }
            pkg.save(path.toFile());
        }
    }

    private static String contentTypes(Path docx) throws Exception {
        try (ZipFile zip = new ZipFile(docx.toFile())) {
            return new String(zip.getInputStream(zip.getEntry("[Content_Types].xml")).readAllBytes());
        }
    }
}
