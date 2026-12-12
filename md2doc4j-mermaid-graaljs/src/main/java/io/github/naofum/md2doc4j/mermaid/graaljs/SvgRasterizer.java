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
package io.github.naofum.md2doc4j.mermaid.graaljs;

import org.apache.batik.transcoder.ErrorHandler;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.ImageTranscoder;
import org.apache.batik.transcoder.image.PNGTranscoder;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SVG を Batik で PNG に変換する。
 */
final class SvgRasterizer {

    private static final Pattern VIEW_BOX = Pattern.compile(
            "<svg\\b[^>]*?\\bviewBox=\"\\s*([-\\d.eE]+)[\\s,]+([-\\d.eE]+)[\\s,]+([\\d.eE]+)[\\s,]+([\\d.eE]+)\\s*\"");

    private SvgRasterizer() {
    }

    /**
     * Batik のクラス読み込み・初期化（初回の PNG 化で 1 秒程度かかる）を先に済ませる。
     */
    static void warmUp() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 40 20\" width=\"40\" height=\"20\">"
                + "<style>.n rect{fill:#ececff;stroke:#9370db}</style>"
                + "<defs><filter id=\"f\"><feGaussianBlur stdDeviation=\"1\"/></filter>"
                + "<marker id=\"m\" orient=\"auto\" markerWidth=\"4\" markerHeight=\"4\"><path d=\"M0 0L4 2L0 4z\"/></marker></defs>"
                + "<g class=\"n\" transform=\"translate(2,2)\"><rect width=\"30\" height=\"14\" filter=\"url(#f)\"/>"
                + "<text x=\"4\" y=\"10\" font-family=\"sans-serif\" font-size=\"8\">Ab字</text></g>"
                + "<path d=\"M2 18 C10 10 20 10 36 18\" marker-end=\"url(#m)\" stroke=\"#333\" fill=\"none\"/></svg>";
        try {
            toPng(svg, sizeOf(svg), 1, new java.util.ArrayList<>());
        } catch (Exception e) {
            // 準備の失敗は実際の描画時に改めて報告される
        }
    }

    record Size(double width, double height) {
    }

    /**
     * SVG の viewBox から表示サイズを求める。
     */
    static Size sizeOf(String svg) {
        Matcher m = VIEW_BOX.matcher(svg);
        if (m.find()) {
            return new Size(Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)));
        }
        throw new IllegalArgumentException("SVG has no viewBox");
    }

    /**
     * @param scale    解像度の倍率（2 なら表示サイズの2倍のピクセル数）
     * @param warnings Batik が報告した回復可能なエラー（不正な CSS の値など）の格納先
     */
    static byte[] toPng(String svg, Size size, double scale, List<String> warnings) throws TranscoderException {
        PNGTranscoder transcoder = new PNGTranscoder();
        transcoder.setErrorHandler(new ErrorHandler() {
            @Override
            public void error(TranscoderException ex) {
                warnings.add(firstLine(ex));
            }

            @Override
            public void fatalError(TranscoderException ex) throws TranscoderException {
                throw ex;
            }

            @Override
            public void warning(TranscoderException ex) {
                warnings.add(firstLine(ex));
            }
        });
        transcoder.addTranscodingHint(ImageTranscoder.KEY_WIDTH, (float) Math.ceil(size.width() * scale));
        transcoder.addTranscodingHint(ImageTranscoder.KEY_HEIGHT, (float) Math.ceil(size.height() * scale));
        transcoder.addTranscodingHint(ImageTranscoder.KEY_BACKGROUND_COLOR, java.awt.Color.WHITE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        TranscoderInput input = new TranscoderInput(new StringReader(svg));
        input.setURI("about:md2doc4j-mermaid.svg");
        transcoder.transcode(input, new TranscoderOutput(out));
        return out.toByteArray();
    }

    private static String firstLine(TranscoderException ex) {
        String message = ex.getException() != null ? ex.getException().getMessage() : ex.getMessage();
        if (message == null) {
            return ex.toString();
        }
        // Batik のメッセージは「元のメッセージ」に本質的な情報がある
        int original = message.indexOf("Original message:");
        String text = original >= 0 ? message.substring(original + "Original message:".length()) : message;
        return text.strip().lines().findFirst().orElse(text);
    }
}
