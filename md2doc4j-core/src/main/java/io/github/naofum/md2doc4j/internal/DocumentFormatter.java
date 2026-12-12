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

import io.github.naofum.md2doc4j.internal.FormatOptions.FontSpec;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.xmlbeans.XmlCursor;
import org.apache.xmlbeans.XmlObject;
import org.openxmlformats.schemas.officeDocument.x2006.sharedTypes.STOnOff1;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTDocDefaults;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTFonts;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPrDefault;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyle;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTStyles;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 用紙・余白・文字の設定（{@link FormatOptions}）を文書に適用する。テンプレートがある場合も、指定した項目だけを上書きする。
 */
public final class DocumentFormatter {

    /** w:rPr の子要素の順序（スキーマの順。Word は順序の違う要素を含む文書を開けないことがある）。 */
    private static final List<String> RPR_ORDER = List.of(
            "rStyle", "rFonts", "b", "bCs", "i", "iCs", "caps", "smallCaps", "strike", "dstrike", "outline",
            "shadow", "emboss", "imprint", "noProof", "snapToGrid", "vanish", "webHidden", "color", "spacing", "w",
            "kern", "position", "sz", "szCs", "highlight", "u", "effect", "bdr", "shd", "fitText", "vertAlign", "rtl",
            "cs", "em", "lang", "eastAsianLayout", "specVanish", "oMath");
    private static final List<String> HEADING_STYLES = List.of(
            StyleResolver.TITLE, "Heading1", "Heading2", "Heading3", "Heading4", "Heading5", "Heading6");

    private DocumentFormatter() {
    }

    public static void apply(XWPFDocument document, FormatOptions options, StyleResolver styles) {
        apply(document, options, styles, Map.of(), new ArrayList<>());
    }

    /**
     * @param values   ヘッダー・フッターの置き換えに使う値（{@link TextTemplate#values}）
     * @param warnings 警告の格納先
     */
    public static void apply(XWPFDocument document, FormatOptions options, StyleResolver styles,
                             Map<String, String> values, List<String> warnings) {
        applyPage(document, options);
        if (!options.fonts().isEmpty()) {
            applyFonts(document, options.fonts(), styles);
        }
        HeadingNumbering.apply(document, styles, options.headingNumbers());
        HeaderFooterWriter.apply(document, options, styles, values, warnings);
    }

    private static void applyPage(XWPFDocument document, FormatOptions options) {
        PageLayout.ensureSection(document);
        CTSectPr sectPr = document.getDocument().getBody().getSectPr();
        if (options.paper() != null || options.landscape() != null) {
            CTPageSz size = sectPr.isSetPgSz() ? sectPr.getPgSz() : sectPr.addNewPgSz();
            int width = options.paper() != null ? options.paper()[0] : twips(size.getW(), PageLayout.A4_WIDTH);
            int height = options.paper() != null ? options.paper()[1] : twips(size.getH(), PageLayout.A4_HEIGHT);
            boolean landscape = options.landscape() != null ? options.landscape()
                    : size.isSetOrient() ? size.getOrient() == STPageOrientation.LANDSCAPE : width > height;
            int shorter = Math.min(width, height);
            int longer = Math.max(width, height);
            size.setW(BigInteger.valueOf(landscape ? longer : shorter));
            size.setH(BigInteger.valueOf(landscape ? shorter : longer));
            if (landscape) {
                size.setOrient(STPageOrientation.LANDSCAPE);
            } else if (size.isSetOrient()) {
                size.unsetOrient();
            }
        }
        if (!options.margins().isEmpty()) {
            CTPageMar margin = sectPr.isSetPgMar() ? sectPr.getPgMar() : sectPr.addNewPgMar();
            for (Map.Entry<String, Integer> e : options.margins().entrySet()) {
                BigInteger v = BigInteger.valueOf(e.getValue());
                switch (e.getKey()) {
                    case "top" -> margin.setTop(v);
                    case "bottom" -> margin.setBottom(v);
                    case "left" -> margin.setLeft(v);
                    case "right" -> margin.setRight(v);
                    case "header" -> margin.setHeader(v);
                    case "footer" -> margin.setFooter(v);
                    default -> throw new IllegalArgumentException("Unknown margin: " + e.getKey());
                }
            }
            if (margin.getHeader() == null) {
                margin.setHeader(BigInteger.valueOf(851));
            }
            if (margin.getFooter() == null) {
                margin.setFooter(BigInteger.valueOf(992));
            }
            if (margin.getGutter() == null) {
                margin.setGutter(BigInteger.ZERO);
            }
        }
    }

    private static void applyFonts(XWPFDocument document, Map<String, FontSpec> fonts, StyleResolver styles) {
        CTStyles ct = (document.getStyles() != null ? document.getStyles() : document.createStyles()).getCtStyles();
        List<Map.Entry<String, FontSpec>> entries = new ArrayList<>(fonts.entrySet());
        // 全体の設定（本文・見出し）を先に、個別のスタイルの設定を後に適用する
        entries.sort(Comparator.comparingInt(e -> switch (e.getKey()) {
            case FormatOptions.BODY -> 0;
            case FormatOptions.HEADING -> 1;
            default -> 2;
        }));
        for (Map.Entry<String, FontSpec> e : entries) {
            switch (e.getKey()) {
                case FormatOptions.BODY -> {
                    CTDocDefaults defaults = ct.isSetDocDefaults() ? ct.getDocDefaults() : ct.addNewDocDefaults();
                    CTRPrDefault rPrDefault = defaults.isSetRPrDefault() ? defaults.getRPrDefault()
                            : defaults.addNewRPrDefault();
                    apply(rPrDefault.isSetRPr() ? rPrDefault.getRPr() : rPrDefault.addNewRPr(), e.getValue());
                    applyToStyle(ct, styles.resolve(StyleResolver.NORMAL), e.getValue());
                }
                case FormatOptions.HEADING -> {
                    for (String id : HEADING_STYLES) {
                        applyToStyle(ct, styles.resolve(id), e.getValue());
                    }
                }
                default -> applyToStyle(ct, styles.resolve(e.getKey()), e.getValue());
            }
        }
    }

    private static void applyToStyle(CTStyles ct, String styleId, FontSpec font) {
        for (CTStyle style : ct.getStyleList()) {
            if (styleId.equals(style.getStyleId())) {
                apply(style.isSetRPr() ? style.getRPr() : style.addNewRPr(), font);
                return;
            }
        }
    }

    static void apply(CTRPr rPr, FontSpec font) {
        if (font.latin() != null || font.eastAsia() != null) {
            CTFonts fonts = rPr.sizeOfRFontsArray() > 0 ? rPr.getRFontsArray(0) : rPr.addNewRFonts();
            if (font.latin() != null) {
                fonts.setAscii(font.latin());
                fonts.setHAnsi(font.latin());
                // テーマのフォントの指定はフォント名より優先されるため外す
                if (fonts.isSetAsciiTheme()) {
                    fonts.unsetAsciiTheme();
                }
                if (fonts.isSetHAnsiTheme()) {
                    fonts.unsetHAnsiTheme();
                }
            }
            if (font.eastAsia() != null) {
                fonts.setEastAsia(font.eastAsia());
                if (fonts.isSetEastAsiaTheme()) {
                    fonts.unsetEastAsiaTheme();
                }
            }
        }
        if (font.bold() != null) {
            while (rPr.sizeOfBArray() > 0) {
                rPr.removeB(0);
            }
            while (rPr.sizeOfBCsArray() > 0) {
                rPr.removeBCs(0);
            }
            if (font.bold()) {
                rPr.addNewB();
                rPr.addNewBCs();
            } else {
                rPr.addNewB().setVal(STOnOff1.OFF);
                rPr.addNewBCs().setVal(STOnOff1.OFF);
            }
        }
        if (font.color() != null) {
            while (rPr.sizeOfColorArray() > 0) {
                rPr.removeColor(0);
            }
            rPr.addNewColor().setVal(font.color());
        }
        if (font.size() != null) {
            while (rPr.sizeOfSzArray() > 0) {
                rPr.removeSz(0);
            }
            while (rPr.sizeOfSzCsArray() > 0) {
                rPr.removeSzCs(0);
            }
            BigInteger halfPoints = BigInteger.valueOf(Math.round(font.size() * 2));
            rPr.addNewSz().setVal(halfPoints);
            rPr.addNewSzCs().setVal(halfPoints);
        }
        sortChildren(rPr, RPR_ORDER);
    }

    /** 子要素をスキーマの順に並べ替える（追加した要素は末尾に付くため）。 */
    static void sortChildren(XmlObject parent, List<String> order) {
        List<XmlObject> children = new ArrayList<>();
        List<Integer> ranks = new ArrayList<>();
        try (XmlCursor cursor = parent.newCursor()) {
            if (!cursor.toFirstChild()) {
                return;
            }
            do {
                int rank = order.indexOf(cursor.getName().getLocalPart());
                children.add(cursor.getObject());
                ranks.add(rank < 0 ? order.size() : rank);
            } while (cursor.toNextSibling());
        }
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < children.size(); i++) {
            indexes.add(i);
        }
        indexes.sort(Comparator.comparingInt(ranks::get));
        for (int i : indexes) {
            try (XmlCursor from = children.get(i).newCursor(); XmlCursor to = parent.newCursor()) {
                to.toEndToken();
                from.moveXml(to);
            }
        }
    }

    private static int twips(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return (int) Double.parseDouble(value.toString());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
