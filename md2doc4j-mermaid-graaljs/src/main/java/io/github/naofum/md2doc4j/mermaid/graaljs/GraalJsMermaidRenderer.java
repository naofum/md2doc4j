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

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.apache.batik.transcoder.TranscoderException;
import org.graalvm.polyglot.PolyglotException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * GraalJS 上で mermaid.js を実行し、Java 内で完結して Mermaid 図を描画する。
 *
 * <p>mermaid の読み込み（数秒かかる）は初回の描画時、または {@link #prepare()} でバックグラウンドで行い、
 * 以降は再利用する。描画は排他的に行う。</p>
 */
public final class GraalJsMermaidRenderer implements DiagramRenderer, AutoCloseable {

    public static final String NAME = "graaljs";
    static final String MERMAID_BUNDLE = "/io/github/naofum/md2doc4j/mermaid/graaljs/mermaid/mermaid-bundle.mjs";

    private static final Logger LOG = LoggerFactory.getLogger(GraalJsMermaidRenderer.class);

    /** PNG の解像度の倍率。 */
    private static final double PNG_SCALE = 2.0;
    /** Java 側の描画処理（SvgFixup など）を変えたら上げる。キャッシュの無効化に使う。 */
    private static final int RENDER_VERSION = 3;
    private static final Map<String, String> BUNDLE_HASHES = new ConcurrentHashMap<>();
    private static final AtomicBoolean BATIK_WARMED = new AtomicBoolean();

    private final String fontFamily;
    private final int fontSize;
    private final String bundleResource;
    private Future<MermaidEngine> engineFuture;

    public GraalJsMermaidRenderer() {
        this("sans-serif", 16);
    }

    /**
     * @param fontFamily 図の文字に使う CSS の font-family
     * @param fontSize   文字サイズ（ピクセル）
     */
    public GraalJsMermaidRenderer(String fontFamily, int fontSize) {
        this(fontFamily, fontSize, MERMAID_BUNDLE);
    }

    /** 計測・プロファイル用に別のバンドル（非圧縮版など）を指定する。 */
    GraalJsMermaidRenderer(String fontFamily, int fontSize, String bundleResource) {
        this.fontFamily = fontFamily;
        this.fontSize = fontSize;
        this.bundleResource = bundleResource;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(String language) {
        return "mermaid".equalsIgnoreCase(language);
    }

    @Override
    public int priority() {
        return 100;
    }

    @Override
    public boolean isAvailable() {
        return GraalJsMermaidRenderer.class.getResource(MERMAID_BUNDLE) != null;
    }

    @Override
    public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
        return rasterize(renderSvg(request));
    }

    /**
     * mermaid.js が出力した SVG を PNG 化し、埋め込み用の結果にする。
     */
    RenderedDiagram rasterize(String svg) throws DiagramRenderException {
        List<String> warnings = new ArrayList<>();
        RenderedDiagram diagram = rasterize(svg, warnings);
        warnings.forEach(w -> LOG.debug("Batik: {}", w));
        return diagram;
    }

    RenderedDiagram rasterize(String svg, List<String> warnings) throws DiagramRenderException {
        try {
            String fixed = SvgFixup.fix(svg);
            SvgRasterizer.Size size = SvgRasterizer.sizeOf(fixed);
            byte[] png = SvgRasterizer.toPng(fixed, size, PNG_SCALE, warnings);
            // Word の SVG 表示は <style> の規則を一部しか適用しないため、規則を各要素に展開した SVG を埋め込む
            String forWord = CssInliner.inline(fixed);
            return new RenderedDiagram(png, forWord,
                    Math.max(1, (int) Math.ceil(size.width())), Math.max(1, (int) Math.ceil(size.height())));
        } catch (Exception e) {
            throw new DiagramRenderException("Failed to rasterize Mermaid SVG: " + rootMessage(e), e);
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t instanceof TranscoderException te && te.getException() != null) {
            t = te.getException();
        }
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    /**
     * Mermaid のソースを SVG 文字列に変換する。
     */
    public synchronized String renderSvg(DiagramRequest request) throws DiagramRenderException {
        try {
            String family = request.option(DiagramRequest.FONT_FAMILY, fontFamily);
            int size = fontSize;
            try {
                size = Integer.parseInt(request.option(DiagramRequest.FONT_SIZE, String.valueOf(fontSize)).trim());
            } catch (NumberFormatException e) {
                LOG.debug("Invalid diagram font size: {}", request.options().get(DiagramRequest.FONT_SIZE));
            }
            String options = "{\"fontFamily\":" + jsonString(family) + ",\"fontSize\":" + size
                    + ",\"theme\":" + jsonString(request.option(DiagramRequest.THEME, "default")) + "}";
            return engine().render(request.source(), options, request.timeout());
        } catch (TimeoutException e) {
            // タイムアウトした Context は状態が不定のため破棄する
            close();
            throw new DiagramRenderException(e.getMessage(), e);
        } catch (MermaidEngine.MermaidException e) {
            throw new DiagramRenderException("Mermaid error: " + e.getMessage(), e);
        } catch (IOException | PolyglotException e) {
            // 例外後の Context は状態が不定のため破棄し、次回作り直す
            close();
            throw new DiagramRenderException("Failed to run mermaid.js: " + e.getMessage(), e);
        }
    }

    /**
     * 同梱している mermaid.js のバージョン。
     */
    public synchronized String mermaidVersion() throws IOException {
        return engine().mermaidVersion();
    }

    /** 読み込み時間の内訳（計測用）。 */
    synchronized String loadReport() throws IOException {
        return engine().loadReport();
    }

    /**
     * mermaid の読み込みと Batik の初期化を、それぞれ別スレッドで始める。
     */
    @Override
    public synchronized void prepare() {
        if (engineFuture != null) {
            return;
        }
        FutureTask<MermaidEngine> task = new FutureTask<>(() -> new MermaidEngine(bundleResource));
        engineFuture = task;
        startDaemon("md2doc4j-mermaid-loader", task);
        if (!BATIK_WARMED.getAndSet(true)) {
            startDaemon("md2doc4j-batik-warmup", SvgRasterizer::warmUp);
        }
    }

    private static void startDaemon(String name, Runnable runnable) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        thread.start();
    }

    private MermaidEngine engine() throws IOException {
        if (engineFuture == null) {
            FutureTask<MermaidEngine> task = new FutureTask<>(() -> new MermaidEngine(bundleResource));
            engineFuture = task;
            task.run();
        }
        try {
            return engineFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while loading mermaid", e);
        } catch (ExecutionException e) {
            engineFuture = null;
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException("Failed to load mermaid: " + cause.getMessage(), cause);
        }
    }

    @Override
    public synchronized void close() {
        if (engineFuture != null) {
            Future<MermaidEngine> future = engineFuture;
            engineFuture = null;
            try {
                // 読み込み中なら完了を待ってから閉じる
                future.get().close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                // 読み込みに失敗した Context は閉じる必要がない
            }
        }
    }

    /**
     * 描画結果のキャッシュキー: 同梱バンドルの内容・Java 側の補正の版・描画設定。
     */
    @Override
    public String cacheKey() {
        return NAME + "/" + bundleHash(bundleResource) + "/" + RENDER_VERSION + "/" + fontFamily + "/" + fontSize + "/" + PNG_SCALE;
    }

    private static String bundleHash(String bundleResource) {
        return BUNDLE_HASHES.computeIfAbsent(bundleResource, resource -> {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                String dir = resource.substring(0, resource.lastIndexOf('/') + 1);
                for (String r : new String[] {resource, dir + MermaidEngine.SHIM}) {
                    try (InputStream in = GraalJsMermaidRenderer.class.getResourceAsStream(r)) {
                        if (in != null) {
                            digest.update(in.readAllBytes());
                        }
                    }
                }
                return HexFormat.of().formatHex(digest.digest(), 0, 8);
            } catch (IOException | NoSuchAlgorithmException e) {
                return "unknown";
            }
        });
    }

    private static String jsonString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
