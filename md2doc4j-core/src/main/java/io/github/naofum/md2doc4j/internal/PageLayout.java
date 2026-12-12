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

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTBody;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;

import java.math.BigInteger;

/**
 * 用紙サイズと本文領域（twip、1/20 ポイント）。
 */
final class PageLayout {

    /** A4 縦 */
    static final int A4_WIDTH = 11906;
    static final int A4_HEIGHT = 16838;
    /** 上下 25mm、左右 20mm */
    static final int MARGIN_TOP_BOTTOM = 1418;
    static final int MARGIN_LEFT_RIGHT = 1134;

    private final int textWidth;
    private final int textHeight;

    private PageLayout(int textWidth, int textHeight) {
        this.textWidth = textWidth;
        this.textHeight = textHeight;
    }

    /** 本文領域の幅（twip）。 */
    int textWidth() {
        return textWidth;
    }

    /** 本文領域の高さ（twip）。 */
    int textHeight() {
        return textHeight;
    }

    /**
     * 文書の最後のセクション設定から本文領域を求める。設定がなければ A4・内蔵の余白とみなす。
     */
    static PageLayout of(XWPFDocument document) {
        CTSectPr sectPr = document.getDocument().getBody().getSectPr();
        int width = A4_WIDTH;
        int height = A4_HEIGHT;
        int left = MARGIN_LEFT_RIGHT;
        int right = MARGIN_LEFT_RIGHT;
        int top = MARGIN_TOP_BOTTOM;
        int bottom = MARGIN_TOP_BOTTOM;
        if (sectPr != null) {
            if (sectPr.isSetPgSz()) {
                CTPageSz size = sectPr.getPgSz();
                width = twips(size.getW(), width);
                height = twips(size.getH(), height);
            }
            if (sectPr.isSetPgMar()) {
                CTPageMar margin = sectPr.getPgMar();
                left = twips(margin.getLeft(), left);
                right = twips(margin.getRight(), right);
                top = Math.abs(twips(margin.getTop(), top));
                bottom = Math.abs(twips(margin.getBottom(), bottom));
            }
        }
        return new PageLayout(Math.max(1440, width - left - right), Math.max(1440, height - top - bottom));
    }

    /**
     * 本文にセクション設定がなければ A4 縦・内蔵の余白を設定する。
     */
    static void ensureSection(XWPFDocument document) {
        CTBody body = document.getDocument().getBody();
        if (body.isSetSectPr()) {
            return;
        }
        CTSectPr sectPr = body.addNewSectPr();
        CTPageSz size = sectPr.addNewPgSz();
        size.setW(BigInteger.valueOf(A4_WIDTH));
        size.setH(BigInteger.valueOf(A4_HEIGHT));
        CTPageMar margin = sectPr.addNewPgMar();
        margin.setTop(BigInteger.valueOf(MARGIN_TOP_BOTTOM));
        margin.setBottom(BigInteger.valueOf(MARGIN_TOP_BOTTOM));
        margin.setLeft(BigInteger.valueOf(MARGIN_LEFT_RIGHT));
        margin.setRight(BigInteger.valueOf(MARGIN_LEFT_RIGHT));
        margin.setHeader(BigInteger.valueOf(851));
        margin.setFooter(BigInteger.valueOf(992));
        margin.setGutter(BigInteger.ZERO);
    }

    /** twip の値（数値、または "1440" のような文字列）を整数にする。単位付きの値は既定値で代用する。 */
    private static int twips(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value != null) {
            try {
                return (int) Double.parseDouble(value.toString());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }
}
