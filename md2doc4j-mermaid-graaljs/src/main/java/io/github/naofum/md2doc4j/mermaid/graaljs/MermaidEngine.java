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

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;
import org.graalvm.polyglot.proxy.ProxyArray;
import org.graalvm.polyglot.proxy.ProxyExecutable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

/**
 * mermaid.js を読み込んだ GraalJS Context。スレッド安全ではないため、呼び出し側で排他する。
 */
final class MermaidEngine implements AutoCloseable {

    /** ES モジュール版で、mermaid より先にスクリプトとして実行する DOM の代替。 */
    static final String SHIM = "shim.js";

    private final Context context;
    private final Value renderFunction;
    private final Value runTimers;
    private String loadReport = "";

    /**
     * @param bundleResource バンドルのリソースパス。{@code .mjs} は ES モジュール（同じディレクトリのチャンクを遅延読み込み）、
     *                       {@code .js} は単一ファイルのスクリプト（プロファイル用の非圧縮版など）として読み込む
     */
    MermaidEngine(String bundleResource) throws IOException {
        boolean module = bundleResource.endsWith(".mjs");
        Context.Builder builder = Context.newBuilder("js")
                .allowHostAccess(HostAccess.NONE)
                .allowExperimentalOptions(true)
                .option("engine.WarnInterpreterOnly", "false")
                .option("js.ecmascript-version", "2023");
        ClasspathFileSystem fileSystem = null;
        String fileName = bundleResource.substring(bundleResource.lastIndexOf('/') + 1);
        if (module) {
            String base = bundleResource.substring(1, bundleResource.lastIndexOf('/'));
            fileSystem = new ClasspathFileSystem(base, MermaidEngine.class.getClassLoader());
            builder.allowIO(IOAccess.newBuilder().fileSystem(fileSystem).build());
        }
        context = builder.build();
        TextMeasurer measurer = new TextMeasurer();
        Value bindings = context.getBindings("js");
        bindings.putMember("__md2doc4jMeasureText", (ProxyExecutable) args -> {
            double[] r = measurer.measure(args[0].asString(), args[1].asString(), args[2].asDouble(),
                    args[3].asString(), args[4].asString());
            return ProxyArray.fromArray(r[0], r[1], r[2]);
        });
        bindings.putMember("__md2doc4jAtob", (ProxyExecutable) args -> Base64Strings.atob(args[0].asString()));
        bindings.putMember("__md2doc4jBtoa", (ProxyExecutable) args -> Base64Strings.btoa(args[0].asString()));
        try {
            long start = System.nanoTime();
            if (module) {
                String shim = bundleResource.substring(0, bundleResource.lastIndexOf('/') + 1) + SHIM;
                context.eval(Source.newBuilder("js", readResource(shim), SHIM).build());
            }
            long shimDone = System.nanoTime();
            Source.Builder source = Source.newBuilder("js", readResource(bundleResource), fileName);
            if (module) {
                source.mimeType("application/javascript+module").uri(fileSystem.path(fileName).toUri());
            }
            context.eval(source.build());
            loadReport = String.format("shim %d ms, mermaid %d ms",
                    (shimDone - start) / 1_000_000, (System.nanoTime() - shimDone) / 1_000_000);
        } catch (PolyglotException e) {
            context.close();
            throw new IOException("Failed to load mermaid bundle: " + e.getMessage(), e);
        }
        renderFunction = bindings.getMember("md2doc4jRender");
        runTimers = bindings.getMember("__md2doc4jRunTimers");
    }

    String mermaidVersion() {
        return context.getBindings("js").getMember("md2doc4jMermaidVersion").execute().asString();
    }

    /** 読み込み時間の内訳（計測用）。 */
    String loadReport() {
        return loadReport;
    }

    private static String readResource(String resource) throws IOException {
        try (InputStream in = MermaidEngine.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Mermaid bundle not found: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Mermaid のソースを SVG に変換する。
     */
    String render(String source, String optionsJson, Duration timeout) throws TimeoutException, MermaidException {
        long deadline = System.nanoTime() + timeout.toNanos();
        String[] result = new String[1];
        String[] error = new String[1];
        boolean[] done = new boolean[1];

        Value promise = renderFunction.execute(source, optionsJson);
        promise.invokeMember("then",
                (ProxyExecutable) args -> {
                    result[0] = args[0].asString();
                    done[0] = true;
                    return null;
                },
                (ProxyExecutable) args -> {
                    error[0] = describe(args.length > 0 ? args[0] : null);
                    done[0] = true;
                    return null;
                });
        // Promise のジョブは呼び出しから戻る時点で実行される。残りはタイマーを1つずつ進める。
        while (!done[0]) {
            if (System.nanoTime() > deadline) {
                throw new TimeoutException("Mermaid rendering timed out after " + timeout);
            }
            if (!runTimers.execute().asBoolean()) {
                if (!done[0]) {
                    throw new MermaidException("Mermaid rendering did not complete (no pending tasks)");
                }
            }
        }
        if (error[0] != null) {
            throw new MermaidException(error[0]);
        }
        return result[0];
    }

    private static String describe(Value error) {
        if (error == null || error.isNull()) {
            return "Unknown error";
        }
        if (error.hasMember("message")) {
            Value message = error.getMember("message");
            if (message != null && message.isString()) {
                return message.asString();
            }
        }
        return error.toString();
    }

    @Override
    public void close() {
        context.close(true);
    }

    static final class MermaidException extends Exception {

        private static final long serialVersionUID = 1L;

        MermaidException(String message) {
            super(message);
        }
    }
}
