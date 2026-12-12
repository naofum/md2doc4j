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

import org.apache.poi.xwpf.usermodel.XWPFAbstractNum;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFNum;
import org.apache.poi.xwpf.usermodel.XWPFNumbering;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLvl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNumPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPrGeneral;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyles;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STLevelSuffix;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STMultiLevelType;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STNumberFormat;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STJc;

import java.math.BigInteger;
import java.util.List;

/**
 * 見出しの番号（1. / 1.1 …）。アウトライン番号の定義を作り、見出しスタイルに結び付ける（Word の「見出しに番号を付ける」と同じ方法）。
 *
 * <p>番号は Word が付けるので、見出しの段落そのものは変えない。目次の見出し（TOC Heading）は見出し 1 を元にしているため、
 * 番号が付かないよう打ち消す。</p>
 */
final class HeadingNumbering {

    private HeadingNumbering() {
    }

    static void apply(XWPFDocument document, StyleResolver styles, List<String> formats) {
        if (formats.isEmpty()) {
            return;
        }
        XWPFNumbering numbering = document.getNumbering() != null ? document.getNumbering()
                : document.createNumbering();
        long maxAbstract = -1;
        for (XWPFAbstractNum a : numbering.getAbstractNums()) {
            maxAbstract = Math.max(maxAbstract, a.getCTAbstractNum().getAbstractNumId().longValue());
        }
        long maxNum = 0;
        for (XWPFNum n : numbering.getNums()) {
            maxNum = Math.max(maxNum, n.getCTNum().getNumId().longValue());
        }
        CTStyles ct = document.getStyles().getCtStyles();

        CTAbstractNum abstractNum = CTAbstractNum.Factory.newInstance();
        BigInteger abstractId = BigInteger.valueOf(maxAbstract + 1);
        abstractNum.setAbstractNumId(abstractId);
        abstractNum.addNewNsid().setVal(new byte[] {0x6D, 0x2D, 0x0C, 0x10});
        abstractNum.addNewMultiLevelType().setVal(STMultiLevelType.MULTILEVEL);
        abstractNum.addNewName().setVal("md2doc4j Headings");
        BigInteger numId = BigInteger.valueOf(maxNum + 1);
        String[] styleIds = new String[formats.size()];
        for (int i = 0; i < 9; i++) {
            CTLvl lvl = abstractNum.addNewLvl();
            lvl.setIlvl(BigInteger.valueOf(i));
            lvl.addNewStart().setVal(BigInteger.ONE);
            lvl.addNewNumFmt().setVal(STNumberFormat.DECIMAL);
            if (i < formats.size()) {
                styleIds[i] = styles.resolve(StyleResolver.heading(i + 1));
                lvl.addNewPStyle().setVal(styleIds[i]);
            }
            lvl.addNewSuff().setVal(STLevelSuffix.SPACE);
            lvl.addNewLvlText().setVal(i < formats.size() ? formats.get(i) : "");
            lvl.addNewLvlJc().setVal(STJc.LEFT);
            if (i < formats.size()) {
                CTPPrGeneral pPr = lvl.addNewPPr();
                pPr.addNewInd().setLeft(BigInteger.ZERO);
                pPr.getInd().setFirstLine(BigInteger.ZERO);
            }
        }
        numbering.addAbstractNum(new XWPFAbstractNum(abstractNum, numbering));
        CTNum num = CTNum.Factory.newInstance();
        num.setNumId(numId);
        num.addNewAbstractNumId().setVal(abstractId);
        numbering.addNum(new XWPFNum(num, numbering));

        for (int i = 0; i < styleIds.length; i++) {
            setNumbering(style(ct, styleIds[i]), numId, i);
        }
        // 見出し 1 を元にした目次の見出しには番号を付けない
        CTStyle tocHeading = style(ct, styles.resolve(StyleResolver.TOC_HEADING));
        if (tocHeading != null) {
            setNumbering(tocHeading, BigInteger.ZERO, 0);
        }
    }

    private static void setNumbering(CTStyle style, BigInteger numId, int level) {
        if (style == null) {
            return;
        }
        CTPPrGeneral pPr = style.isSetPPr() ? style.getPPr() : style.addNewPPr();
        CTNumPr numPr = pPr.isSetNumPr() ? pPr.getNumPr() : pPr.addNewNumPr();
        if (level > 0 || numId.signum() != 0) {
            (numPr.isSetIlvl() ? numPr.getIlvl() : numPr.addNewIlvl()).setVal(BigInteger.valueOf(level));
        }
        (numPr.isSetNumId() ? numPr.getNumId() : numPr.addNewNumId()).setVal(numId);
    }

    private static CTStyle style(CTStyles ct, String id) {
        for (CTStyle style : ct.getStyleList()) {
            if (id.equals(style.getStyleId())) {
                return style;
            }
        }
        return null;
    }

    /**
     * 見出しの番号の文字（目次の項目に使う）。Word と同じく、上位の番号が増えたら下位を 1 に戻す。
     */
    static final class Counter {

        private final List<String> formats;
        private final int[] counts = new int[9];

        Counter(List<String> formats) {
            this.formats = formats;
        }

        /** @return 番号の文字。番号を付けないレベルなら空文字 */
        String next(int level) {
            int i = Math.max(1, Math.min(9, level)) - 1;
            if (i >= formats.size()) {
                return "";
            }
            counts[i]++;
            for (int j = i + 1; j < counts.length; j++) {
                counts[j] = 0;
            }
            String text = formats.get(i);
            for (int j = 0; j <= i; j++) {
                text = text.replace("%" + (j + 1), String.valueOf(Math.max(1, counts[j])));
            }
            return text;
        }
    }
}
