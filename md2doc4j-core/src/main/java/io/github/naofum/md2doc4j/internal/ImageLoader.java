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

import org.apache.poi.xwpf.usermodel.Document;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;

/**
 * Markdown の画像（ローカルファイル・data URI）を読み込む。
 *
 * <p>http(s) の画像はダウンロードしない（オフラインでの変換・情報漏えいの防止）。形式はファイルの中身で判定する。</p>
 */
final class ImageLoader {

    private ImageLoader() {
    }

    /**
     * @param data        画像データ
     * @param pictureType POI の画像種別（{@link Document#PICTURE_TYPE_PNG} など）
     * @param fileName    docx 内のファイル名に使う名前
     */
    record LoadedImage(byte[] data, int pictureType, String fileName, int widthPx, int heightPx) {
    }

    /** 読み込めなかった理由。 */
    static final class ImageException extends Exception {

        private static final long serialVersionUID = 1L;

        ImageException(String message) {
            super(message);
        }
    }

    static boolean isRemote(String destination) {
        String lower = destination.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//");
    }

    static LoadedImage load(String destination, Path baseDirectory) throws ImageException {
        if (destination == null || destination.isBlank()) {
            throw new ImageException("empty image path");
        }
        byte[] data;
        String fileName;
        if (destination.regionMatches(true, 0, "data:", 0, 5)) {
            data = decodeDataUri(destination);
            fileName = "image";
        } else if (isRemote(destination)) {
            throw new ImageException("remote images are not downloaded: " + destination);
        } else {
            Path path = resolve(destination, baseDirectory);
            if (!Files.isRegularFile(path)) {
                throw new ImageException("image not found: " + path);
            }
            try {
                data = Files.readAllBytes(path);
            } catch (IOException e) {
                throw new ImageException("cannot read image " + path + ": " + e.getMessage());
            }
            fileName = path.getFileName().toString();
        }
        int type = detectType(data);
        if (type < 0) {
            throw new ImageException("unsupported image format: " + destination
                    + (looksLikeSvg(data) ? " (SVG images are not supported yet)" : ""));
        }
        int[] size = dimensions(data);
        if (size == null) {
            throw new ImageException("cannot read image size: " + destination);
        }
        return new LoadedImage(data, type, fileName, size[0], size[1]);
    }

    private static Path resolve(String destination, Path baseDirectory) throws ImageException {
        String path = destination;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        int fragment = path.indexOf('#');
        if (fragment >= 0) {
            path = path.substring(0, fragment);
        }
        if (path.regionMatches(true, 0, "file:", 0, 5)) {
            path = path.substring(5).replaceFirst("^/+(?=[A-Za-z]:)", "");
        }
        try {
            path = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            // % を含むファイル名などはそのまま使う
        }
        try {
            Path p = Path.of(path);
            return p.isAbsolute() || baseDirectory == null ? p : baseDirectory.resolve(p).normalize();
        } catch (InvalidPathException e) {
            throw new ImageException("invalid image path: " + destination);
        }
    }

    private static byte[] decodeDataUri(String uri) throws ImageException {
        int comma = uri.indexOf(',');
        if (comma < 0 || !uri.substring(0, comma).toLowerCase(Locale.ROOT).endsWith(";base64")) {
            throw new ImageException("only base64 data URIs are supported");
        }
        try {
            return Base64.getMimeDecoder().decode(uri.substring(comma + 1));
        } catch (IllegalArgumentException e) {
            throw new ImageException("invalid base64 data URI");
        }
    }

    static int detectType(byte[] d) {
        if (d.length >= 8 && (d[0] & 0xff) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
            return Document.PICTURE_TYPE_PNG;
        }
        if (d.length >= 3 && (d[0] & 0xff) == 0xFF && (d[1] & 0xff) == 0xD8 && (d[2] & 0xff) == 0xFF) {
            return Document.PICTURE_TYPE_JPEG;
        }
        if (d.length >= 6 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F' && d[3] == '8') {
            return Document.PICTURE_TYPE_GIF;
        }
        if (d.length >= 2 && d[0] == 'B' && d[1] == 'M') {
            return Document.PICTURE_TYPE_BMP;
        }
        return -1;
    }

    private static boolean looksLikeSvg(byte[] data) {
        String head = new String(data, 0, Math.min(data.length, 512), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        return head.contains("<svg");
    }

    /** 画像全体を復号せずに幅・高さ（ピクセル）を読む。 */
    private static int[] dimensions(byte[] data) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[] {reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
