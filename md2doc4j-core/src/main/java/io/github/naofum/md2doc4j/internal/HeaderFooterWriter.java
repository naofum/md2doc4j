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

import io.github.naofum.md2doc4j.internal.FormatOptions.HeaderFooter;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFHeaderFooter;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.xmlbeans.impl.xb.xmlschema.SpaceAttribute;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTR;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTabs;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTText;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STFldCharType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STHdrFtr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STTabJc;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * ヘッダー・フッター（左・中央・右、ページ番号のフィールド）を書く。テンプレートにあるものは内容を置き換える。
 */
final class HeaderFooterWriter {

    private HeaderFooterWriter() {
    }

    static void apply(XWPFDocument document, FormatOptions options, StyleResolver styles, Map<String, String> values,
                      List<String> warnings) {
        if (options.header() == null && options.footer() == null && options.differentFirstPage() == null) {
            return;
        }
        PageLayout.ensureSection(document);
        CTSectPr sectPr = document.getDocument().getBody().getSectPr();
        XWPFHeaderFooterPolicy policy = new XWPFHeaderFooterPolicy(document, sectPr);
        int width = PageLayout.of(document).textWidth();
        List<String> missing = new ArrayList<>();
        if (options.header() != null) {
            write(policy.createHeader(STHdrFtr.DEFAULT), options.header(), styles.resolve(StyleResolver.HEADER),
                    width, values, missing);
        }
        if (options.footer() != null) {
            write(policy.createFooter(STHdrFtr.DEFAULT), options.footer(), styles.resolve(StyleResolver.FOOTER),
                    width, values, missing);
        }
        if (Boolean.TRUE.equals(options.differentFirstPage())) {
            if (!sectPr.isSetTitlePg()) {
                sectPr.addNewTitlePg();
            }
            // 1 ページ目のヘッダー・フッターは空にする（テンプレートにあれば置き換える）
            clear(policy.createHeader(STHdrFtr.FIRST)).setStyle(styles.resolve(StyleResolver.HEADER));
            clear(policy.createFooter(STHdrFtr.FIRST)).setStyle(styles.resolve(StyleResolver.FOOTER));
        } else if (Boolean.FALSE.equals(options.differentFirstPage()) && sectPr.isSetTitlePg()) {
            sectPr.unsetTitlePg();
        }
        for (String name : new LinkedHashSet<>(missing)) {
            warnings.add("Header/footer: no value for {" + name + "} (add it to the front matter)");
        }
    }

    private static void write(XWPFHeaderFooter part, HeaderFooter spec, String styleId, int width,
                              Map<String, String> values, List<String> missing) {
        XWPFParagraph p = clear(part);
        p.setStyle(styleId);
        if (spec.centerOnly()) {
            p.setAlignment(ParagraphAlignment.CENTER);
            append(p, spec.center(), values, missing);
            return;
        }
        CTPPr pPr = p.getCTP().isSetPPr() ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTTabs tabs = pPr.isSetTabs() ? pPr.getTabs() : pPr.addNewTabs();
        tabs.addNewTab().setVal(STTabJc.CENTER);
        tabs.getTabArray(0).setPos(BigInteger.valueOf(width / 2));
        tabs.addNewTab().setVal(STTabJc.RIGHT);
        tabs.getTabArray(1).setPos(BigInteger.valueOf(width));
        append(p, spec.left(), values, missing);
        p.createRun().addTab();
        append(p, spec.center(), values, missing);
        p.createRun().addTab();
        append(p, spec.right(), values, missing);
    }

    /** 内容を消して、空の段落を 1 つだけにする。 */
    private static XWPFParagraph clear(XWPFHeaderFooter part) {
        for (XWPFTable table : new ArrayList<>(part.getTables())) {
            part.removeTable(table);
        }
        for (XWPFParagraph paragraph : new ArrayList<>(part.getParagraphs())) {
            part.removeParagraph(paragraph);
        }
        return part.createParagraph();
    }

    private static void append(XWPFParagraph p, String template, Map<String, String> values, List<String> missing) {
        if (template == null || template.isEmpty()) {
            return;
        }
        for (TextTemplate.Segment segment : TextTemplate.expand(template, values, true, missing)) {
            if (segment.field() == null) {
                XWPFRun run = p.createRun();
                run.setText(segment.text());
                CTText t = run.getCTR().getTArray(0);
                t.setSpace(SpaceAttribute.Space.PRESERVE);
            } else {
                field(p, segment.field());
            }
        }
    }

    /** {@code PAGE} などのフィールド。結果には仮の値を入れる（Word が表示・印刷時に更新する）。 */
    private static void field(XWPFParagraph p, String instruction) {
        p.getCTP().addNewR().addNewFldChar().setFldCharType(STFldCharType.BEGIN);
        CTText instr = p.getCTP().addNewR().addNewInstrText();
        instr.setStringValue(" " + instruction + " ");
        instr.setSpace(SpaceAttribute.Space.PRESERVE);
        p.getCTP().addNewR().addNewFldChar().setFldCharType(STFldCharType.SEPARATE);
        CTR result = p.getCTP().addNewR();
        result.addNewT().setStringValue("1");
        p.getCTP().addNewR().addNewFldChar().setFldCharType(STFldCharType.END);
    }
}
