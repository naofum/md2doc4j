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
import org.apache.xmlbeans.XmlException;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNumLvl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTNumbering;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.NumberingDocument;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;

/**
 * 箇条書き・番号付きリストの番号定義（numbering.xml）を管理する。
 *
 * <p>内蔵の抽象番号定義（箇条書き用・番号用）を文書に追加し、箇条書きは 1 つの番号インスタンスを共有する。
 * 番号付きリストは、Markdown のリストごとに新しい番号インスタンスを作り、開始番号を指定する（番号が前のリストから続かない）。</p>
 */
final class ListNumbering {

    private static final String DEFAULT_NUMBERING = "default-numbering.xml";
    /** 番号定義の 1 段あたりの字下げ（twip）。default-numbering.xml と合わせる。 */
    static final int LEVEL_INDENT = 420;

    private final XWPFDocument document;
    private XWPFNumbering numbering;
    private BigInteger bulletAbstract;
    private BigInteger orderedAbstract;
    private BigInteger bulletNum;

    ListNumbering(XWPFDocument document) {
        this.document = document;
    }

    BigInteger bullet() {
        init();
        if (bulletNum == null) {
            bulletNum = addNum(bulletAbstract, -1, 0);
        }
        return bulletNum;
    }

    /**
     * @param level リストの深さ（0 から）
     * @param start 開始番号
     */
    BigInteger ordered(int level, int start) {
        init();
        return addNum(orderedAbstract, level, start);
    }

    private BigInteger addNum(BigInteger abstractId, int level, int start) {
        long max = 0;
        for (XWPFNum num : numbering.getNums()) {
            max = Math.max(max, num.getCTNum().getNumId().longValue());
        }
        CTNum ct = CTNum.Factory.newInstance();
        BigInteger numId = BigInteger.valueOf(max + 1);
        ct.setNumId(numId);
        ct.addNewAbstractNumId().setVal(abstractId);
        if (level >= 0) {
            CTNumLvl override = ct.addNewLvlOverride();
            override.setIlvl(BigInteger.valueOf(level));
            override.addNewStartOverride().setVal(BigInteger.valueOf(start));
        }
        numbering.addNum(new XWPFNum(ct, numbering));
        return numId;
    }

    private void init() {
        if (numbering != null) {
            return;
        }
        numbering = document.getNumbering() != null ? document.getNumbering() : document.createNumbering();
        long max = -1;
        for (XWPFAbstractNum abstractNum : numbering.getAbstractNums()) {
            max = Math.max(max, abstractNum.getCTAbstractNum().getAbstractNumId().longValue());
        }
        CTNumbering defaults = loadDefaults();
        CTAbstractNum[] definitions = defaults.getAbstractNumArray();
        bulletAbstract = addAbstract(definitions[0], ++max);
        orderedAbstract = addAbstract(definitions[1], ++max);
    }

    private BigInteger addAbstract(CTAbstractNum definition, long id) {
        CTAbstractNum copy = (CTAbstractNum) definition.copy();
        copy.setAbstractNumId(BigInteger.valueOf(id));
        return numbering.addAbstractNum(new XWPFAbstractNum(copy, numbering));
    }

    private static CTNumbering loadDefaults() {
        try (InputStream in = ListNumbering.class.getResourceAsStream(DEFAULT_NUMBERING)) {
            if (in == null) {
                throw new IllegalStateException(DEFAULT_NUMBERING + " not found");
            }
            return NumberingDocument.Factory.parse(in).getNumbering();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (XmlException e) {
            throw new IllegalStateException("Invalid " + DEFAULT_NUMBERING, e);
        }
    }
}
