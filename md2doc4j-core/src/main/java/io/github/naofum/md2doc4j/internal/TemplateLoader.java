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
package io.github.naofum.md2doc4j.internal;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.openxml4j.opc.PackageRelationship;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFRelation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * テンプレートを読み込み、本文を空にした文書を返す。テンプレートを指定しない場合は内蔵テンプレート（A4・内蔵スタイル）。
 *
 * <ul>
 *   <li>.docx: そのまま読み込む</li>
 *   <li>.dotx: 本文の Content-Type を「テンプレート」から「文書」に変える（形式は拡張子ではなく中身で判定する）</li>
 *   <li>.dotm / .docm: マクロ（vbaProject）を取り除いて「文書」にする</li>
 * </ul>
 * <p>本文の要素は削除するが、{@code w:body} 直下の {@code w:sectPr}（用紙・余白・ヘッダー/フッター参照）は残る。</p>
 */
public final class TemplateLoader {

    private static final String VBA_RELATIONSHIP = "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final String VBA_DATA_RELATIONSHIP = "http://schemas.microsoft.com/office/2006/relationships/wordVbaData";

    private TemplateLoader() {
    }

    public static XWPFDocument load(Path template) throws IOException {
        return load(template, new ArrayList<>());
    }

    /**
     * @param warnings テンプレートの扱いに関する警告（マクロを取り除いたなど）の格納先
     */
    public static XWPFDocument load(Path template, List<String> warnings) throws IOException {
        XWPFDocument document;
        if (template == null) {
            document = new XWPFDocument();
            document.createStyles().setStyles(StyleResolver.defaults());
        } else {
            document = open(template, warnings);
            for (int i = document.getBodyElements().size() - 1; i >= 0; i--) {
                document.removeBodyElement(i);
            }
        }
        PageLayout.ensureSection(document);
        return document;
    }

    private static XWPFDocument open(Path template, List<String> warnings) throws IOException {
        OPCPackage pkg;
        try (InputStream in = Files.newInputStream(template)) {
            pkg = OPCPackage.open(in);
        } catch (InvalidFormatException | RuntimeException e) {
            throw new IOException("Not a Word document or template: " + template + " (" + e.getMessage() + ")", e);
        }
        String documentType = XWPFRelation.DOCUMENT.getContentType();
        for (XWPFRelation relation : List.of(XWPFRelation.TEMPLATE, XWPFRelation.MACRO_DOCUMENT,
                XWPFRelation.MACRO_TEMPLATE_DOCUMENT)) {
            if (!pkg.getPartsByContentType(relation.getContentType()).isEmpty()) {
                pkg.replaceContentType(relation.getContentType(), documentType);
            }
        }
        if (removeMacros(pkg)) {
            warnings.add("Macros in the template were removed: " + template.getFileName());
        }
        if (pkg.getPartsByContentType(documentType).isEmpty()) {
            pkg.revert();
            throw new IOException("Not a Word document or template: " + template);
        }
        return new XWPFDocument(pkg);
    }

    /** vbaProject（マクロ）と関連する部分を取り除く。.docx にマクロが含まれると Word は開けないため。 */
    private static boolean removeMacros(OPCPackage pkg) {
        boolean removed = false;
        for (PackagePart part : pkg.getPartsByContentType(XWPFRelation.DOCUMENT.getContentType())) {
            List<PackageRelationship> macros = new ArrayList<>();
            try {
                for (PackageRelationship rel : part.getRelationships()) {
                    String type = rel.getRelationshipType().toLowerCase(Locale.ROOT);
                    if (type.equals(VBA_RELATIONSHIP.toLowerCase(Locale.ROOT))
                            || type.equals(VBA_DATA_RELATIONSHIP.toLowerCase(Locale.ROOT))) {
                        macros.add(rel);
                    }
                }
            } catch (InvalidFormatException e) {
                continue;
            }
            for (PackageRelationship rel : macros) {
                try {
                    PackagePart target = part.getRelatedPart(rel);
                    // vbaProject.bin が持つ関連（vbaData.xml など）も取り除く
                    for (PackageRelationship inner : target.getRelationships()) {
                        if (inner.getTargetMode() == org.apache.poi.openxml4j.opc.TargetMode.INTERNAL) {
                            pkg.removePart(target.getRelatedPart(inner));
                        }
                    }
                    pkg.removePart(target);
                } catch (InvalidFormatException | IllegalArgumentException e) {
                    // 関連先が見つからない場合は関連だけを取り除く
                }
                part.removeRelationship(rel.getId());
                removed = true;
            }
        }
        return removed;
    }
}
