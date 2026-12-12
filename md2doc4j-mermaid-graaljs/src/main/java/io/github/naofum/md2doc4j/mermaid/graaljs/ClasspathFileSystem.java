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

import org.graalvm.polyglot.io.FileSystem;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AccessMode;
import java.nio.file.DirectoryStream;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * クラスパス上のリソースを読み取り専用で GraalJS に見せるファイルシステム。
 *
 * <p>ES モジュールのチャンク（{@code import()} で遅延読み込みされる図ごとのコード）を、
 * jar 内・クラスディレクトリのどちらからでも読めるようにする。仮想ルート配下のパスだけを扱い、
 * それ以外のファイルにはアクセスさせない。</p>
 */
final class ClasspathFileSystem implements FileSystem {

    private final Path root;
    private final String resourceBase;
    private final ClassLoader loader;
    private final Map<String, byte[]> cache = new ConcurrentHashMap<>();

    /**
     * @param resourceBase リソースの基準パス（先頭の / なし、末尾の / なし）
     */
    ClasspathFileSystem(String resourceBase, ClassLoader loader) {
        this.resourceBase = resourceBase;
        this.loader = loader;
        this.root = Paths.get(System.getProperty("java.io.tmpdir"), "md2doc4j-virtual-modules").toAbsolutePath().normalize();
    }

    /** 仮想ルート上のパス（GraalJS に渡すモジュールの位置）。 */
    Path path(String relative) {
        return root.resolve(relative).normalize();
    }

    @Override
    public Path parsePath(URI uri) {
        return Paths.get(uri);
    }

    @Override
    public Path parsePath(String path) {
        return Paths.get(path);
    }

    @Override
    public void checkAccess(Path path, Set<? extends AccessMode> modes, LinkOption... linkOptions) throws IOException {
        if (modes.contains(AccessMode.WRITE) || modes.contains(AccessMode.EXECUTE)) {
            throw new IOException("Read-only file system: " + path);
        }
        if (!isDirectory(path)) {
            bytes(path);
        }
    }

    @Override
    public void createDirectory(Path dir, FileAttribute<?>... attrs) throws IOException {
        throw new IOException("Read-only file system: " + dir);
    }

    @Override
    public void delete(Path path) throws IOException {
        throw new IOException("Read-only file system: " + path);
    }

    @Override
    public SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs)
            throws IOException {
        for (OpenOption option : options) {
            if (option != StandardOpenOption.READ) {
                throw new IOException("Read-only file system: " + path);
            }
        }
        return new ReadOnlyChannel(bytes(path));
    }

    @Override
    public DirectoryStream<Path> newDirectoryStream(Path dir, DirectoryStream.Filter<? super Path> filter)
            throws IOException {
        throw new IOException("Directory listing is not supported: " + dir);
    }

    @Override
    public Path toAbsolutePath(Path path) {
        return path.isAbsolute() ? path : root.resolve(path);
    }

    @Override
    public Path toRealPath(Path path, LinkOption... linkOptions) {
        return toAbsolutePath(path).normalize();
    }

    @Override
    public Map<String, Object> readAttributes(Path path, String attributes, LinkOption... options) throws IOException {
        boolean directory = isDirectory(path);
        long size = directory ? 0 : bytes(path).length;
        Map<String, Object> result = new HashMap<>();
        FileTime epoch = FileTime.fromMillis(0);
        result.put("isRegularFile", !directory);
        result.put("isDirectory", directory);
        result.put("isSymbolicLink", false);
        result.put("isOther", false);
        result.put("size", size);
        result.put("lastModifiedTime", epoch);
        result.put("lastAccessTime", epoch);
        result.put("creationTime", epoch);
        result.put("fileKey", null);
        return result;
    }

    private boolean isDirectory(Path path) {
        Path p = toAbsolutePath(path).normalize();
        return p.equals(root) || p.equals(root.resolve("chunks"));
    }

    private byte[] bytes(Path path) throws IOException {
        Path p = toAbsolutePath(path).normalize();
        if (!p.startsWith(root)) {
            throw new NoSuchFileException(path.toString());
        }
        String relative = root.relativize(p).toString().replace('\\', '/');
        byte[] cached = cache.get(relative);
        if (cached != null) {
            return cached;
        }
        try (InputStream in = loader.getResourceAsStream(resourceBase + "/" + relative)) {
            if (in == null) {
                throw new NoSuchFileException(path.toString());
            }
            byte[] data = in.readAllBytes();
            cache.put(relative, data);
            return data;
        }
    }

    private static final class ReadOnlyChannel implements SeekableByteChannel {

        private final byte[] data;
        private int position;
        private boolean open = true;

        ReadOnlyChannel(byte[] data) {
            this.data = data;
        }

        @Override
        public int read(ByteBuffer dst) {
            if (position >= data.length) {
                return -1;
            }
            int n = Math.min(dst.remaining(), data.length - position);
            dst.put(data, position, n);
            position += n;
            return n;
        }

        @Override
        public int write(ByteBuffer src) {
            throw new NonWritableChannelException();
        }

        @Override
        public long position() {
            return position;
        }

        @Override
        public SeekableByteChannel position(long newPosition) {
            position = (int) Math.min(newPosition, data.length);
            return this;
        }

        @Override
        public long size() {
            return data.length;
        }

        @Override
        public SeekableByteChannel truncate(long size) {
            throw new NonWritableChannelException();
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void close() {
            open = false;
        }
    }
}
