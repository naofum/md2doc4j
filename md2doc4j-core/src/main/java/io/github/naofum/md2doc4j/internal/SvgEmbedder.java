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

import org.apache.poi.common.usermodel.PictureType;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFPicture;
import org.apache.xmlbeans.XmlCursor;
import org.openxmlformats.schemas.drawingml.x2006.main.CTBlip;
import org.openxmlformats.schemas.drawingml.x2006.main.CTOfficeArtExtension;
import org.openxmlformats.schemas.drawingml.x2006.main.CTOfficeArtExtensionList;

import javax.xml.namespace.QName;
import java.nio.charset.StandardCharsets;

/**
 * PNG で埋め込んだ画像に、Office 2016 以降の SVG 拡張（{@code asvg:svgBlip}）で SVG を追加する。
 *
 * <p>SVG に対応した Word はベクターで表示・印刷し、対応しないアプリは PNG を表示する。</p>
 */
final class SvgEmbedder {

    /** Office の SVG 拡張の URI */
    static final String SVG_EXTENSION_URI = "{96DAC541-7B7A-43D3-8B79-37D633B846F1}";
    static final String SVG_NAMESPACE = "http://schemas.microsoft.com/office/drawing/2016/SVG/main";
    private static final String RELATIONSHIP_NAMESPACE =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private SvgEmbedder() {
    }

    static void addSvg(XWPFDocument document, XWPFPicture picture, String svg) throws InvalidFormatException {
        String id = document.addPictureData(svg.getBytes(StandardCharsets.UTF_8), PictureType.SVG);
        CTBlip blip = picture.getCTPicture().getBlipFill().getBlip();
        CTOfficeArtExtensionList extensions = blip.isSetExtLst() ? blip.getExtLst() : blip.addNewExtLst();
        CTOfficeArtExtension extension = extensions.addNewExt();
        extension.setUri(SVG_EXTENSION_URI);
        try (XmlCursor cursor = extension.newCursor()) {
            cursor.toEndToken();
            cursor.beginElement(new QName(SVG_NAMESPACE, "svgBlip", "asvg"));
            cursor.insertAttributeWithValue(new QName(RELATIONSHIP_NAMESPACE, "embed", "r"), id);
        }
    }
}
