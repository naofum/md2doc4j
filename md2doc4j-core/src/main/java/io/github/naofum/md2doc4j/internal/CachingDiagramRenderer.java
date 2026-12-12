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

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 描画結果をメモリと（指定があれば）ディレクトリにキャッシュする {@link DiagramRenderer} のラッパー。
 *
 * <p>キーは描画エンジンの {@link DiagramRenderer#cacheKey()}・言語・図のソースのハッシュ。
 * キャッシュに当たれば描画エンジンを呼ばないため、エンジンの読み込み自体も発生しない。</p>
 */
public final class CachingDiagramRenderer implements DiagramRenderer {

    private static final Logger LOG = LoggerFactory.getLogger(CachingDiagramRenderer.class);
    private static final int MEMORY_ENTRIES = 256;

    private final DiagramRenderer delegate;
    private final Path directory;
    private final Map<String, RenderedDiagram> memory = new ConcurrentHashMap<>();

    /**
     * @param directory キャッシュを保存するディレクトリ。{@code null} ならメモリのみ
     */
    public CachingDiagramRenderer(DiagramRenderer delegate, Path directory) {
        this.delegate = delegate;
        this.directory = directory;
    }

    public DiagramRenderer delegate() {
        return delegate;
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public boolean supports(String language) {
        return delegate.supports(language);
    }

    @Override
    public boolean isAvailable() {
        return delegate.isAvailable();
    }

    @Override
    public int priority() {
        return delegate.priority();
    }

    @Override
    public String cacheKey() {
        return delegate.cacheKey();
    }

    @Override
    public void prepare() {
        delegate.prepare();
    }

    /**
     * キャッシュにあるか（描画の準備が必要かの判断に使う）。
     */
    public boolean isCached(DiagramRequest request) {
        String key = key(request);
        if (key == null) {
            return false;
        }
        return memory.containsKey(key) || (directory != null && Files.exists(directory.resolve(key + ".properties")));
    }

    @Override
    public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
        String key = key(request);
        if (key == null) {
            return delegate.render(request);
        }
        RenderedDiagram cached = memory.get(key);
        if (cached == null && directory != null) {
            cached = read(key);
        }
        if (cached != null) {
            remember(key, cached);
            return cached;
        }
        RenderedDiagram diagram = delegate.render(request);
        remember(key, diagram);
        if (directory != null) {
            write(key, diagram);
        }
        return diagram;
    }

    private void remember(String key, RenderedDiagram diagram) {
        if (memory.size() >= MEMORY_ENTRIES) {
            memory.clear();
        }
        memory.put(key, diagram);
    }

    private String key(DiagramRequest request) {
        String rendererKey = delegate.cacheKey();
        if (rendererKey == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : new String[] {rendererKey, request.language(), request.source(),
                    request.options().toString()}) {
                digest.update(part.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private RenderedDiagram read(String key) {
        Path meta = directory.resolve(key + ".properties");
        if (!Files.exists(meta)) {
            return null;
        }
        try {
            Properties props = new Properties();
            try (var in = Files.newBufferedReader(meta, StandardCharsets.UTF_8)) {
                props.load(in);
            }
            byte[] png = Files.readAllBytes(directory.resolve(key + ".png"));
            Path svgFile = directory.resolve(key + ".svg");
            String svg = Files.exists(svgFile) ? Files.readString(svgFile, StandardCharsets.UTF_8) : null;
            return new RenderedDiagram(png, svg,
                    Integer.parseInt(props.getProperty("width")), Integer.parseInt(props.getProperty("height")));
        } catch (IOException | RuntimeException e) {
            LOG.debug("Ignoring unreadable diagram cache entry {}", key, e);
            return null;
        }
    }

    private void write(String key, RenderedDiagram diagram) {
        try {
            Files.createDirectories(directory);
            writeAtomically(directory.resolve(key + ".png"), diagram.png());
            if (diagram.svg() != null) {
                writeAtomically(directory.resolve(key + ".svg"), diagram.svg().getBytes(StandardCharsets.UTF_8));
            }
            String meta = "width=" + diagram.width() + "\nheight=" + diagram.height() + "\n";
            // メタデータを最後に書くことで、途中で失敗した不完全なエントリを読まない
            writeAtomically(directory.resolve(key + ".properties"), meta.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOG.warn("Failed to write diagram cache to {}: {}", directory, e.getMessage());
        }
    }

    private static void writeAtomically(Path target, byte[] data) throws IOException {
        Path tmp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
        try {
            Files.write(tmp, data);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
