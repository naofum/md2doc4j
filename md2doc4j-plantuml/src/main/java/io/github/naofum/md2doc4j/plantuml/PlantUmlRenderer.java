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
package io.github.naofum.md2doc4j.plantuml;

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * PlantUML（Apache-2.0 版 {@code net.sourceforge.plantuml:plantuml-asl}）で {@code ```plantuml} / {@code ```puml}
 * を描画する。
 *
 * <ul>
 *   <li>JVM 内で描画する（外部コマンド不要）。レイアウトは既定で Smetana（外部の Graphviz を使わない）。
 *       設定 {@code diagram.plantuml.layout: dot} で Graphviz を使う</li>
 *   <li>PNG（表示の 2 倍の大きさ）と SVG を出力する。図のソース（メタデータ）は埋め込まない</li>
 *   <li>PlantUML は JVM 全体で共有する状態（セキュリティの設定など）を持つため、描画は専用の 1 つのスレッドで順に行う</li>
 *   <li>構文の誤りは例外にする（md2doc4j は図をコードとして出力し、警告する）</li>
 * </ul>
 *
 * <p>PlantUML の jar がクラスパスにない場合は利用不可（{@link #isAvailable()} が {@code false}）。
 * PlantUML のクラスは {@link PlantUmlEngine} からだけ参照する。</p>
 */
public final class PlantUmlRenderer implements DiagramRenderer {

    public static final String NAME = "plantuml";
    /** Java 側の処理（ソースの前処理・SVG の補正）を変えたら上げる。キャッシュの無効化に使う。 */
    private static final int RENDER_VERSION = 1;
    private static final Set<String> LANGUAGES = Set.of("plantuml", "puml");

    /** PlantUML の描画を行うスレッド（JVM 全体で 1 つ） */
    private static ExecutorService executor = newExecutor();

    private volatile Boolean available;
    private volatile boolean prepared;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public boolean supports(String language) {
        return language != null && LANGUAGES.contains(language.toLowerCase(Locale.ROOT));
    }

    @Override
    public boolean isAvailable() {
        Boolean result = available;
        if (result == null) {
            try {
                Class.forName("net.sourceforge.plantuml.SourceStringReader", false,
                        PlantUmlRenderer.class.getClassLoader());
                result = true;
            } catch (ClassNotFoundException | LinkageError e) {
                result = false;
            }
            available = result;
        }
        return result;
    }

    @Override
    public String cacheKey() {
        return isAvailable() ? NAME + "/" + PlantUmlEngine.version() + "/" + RENDER_VERSION : null;
    }

    /** PlantUML のクラスの読み込み（初回は 1 秒ほどかかる）を、別のスレッドで先に始める。 */
    @Override
    public void prepare() {
        if (!prepared && isAvailable()) {
            prepared = true;
            executor().submit(() -> {
                PlantUmlEngine.warmUp();
                return null;
            });
        }
    }

    @Override
    public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
        if (!isAvailable()) {
            throw new DiagramRenderException("PlantUML is not on the classpath (net.sourceforge.plantuml:plantuml-asl)");
        }
        Future<RenderedDiagram> future = executor().submit(
                (Callable<RenderedDiagram>) () -> PlantUmlEngine.render(request));
        try {
            return future.get(request.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            replaceExecutor();
            throw new DiagramRenderException("PlantUML timed out after " + request.timeout());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof DiagramRenderException dre) {
                throw dre;
            }
            throw new DiagramRenderException("PlantUML failed: " + cause, cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DiagramRenderException("Interrupted while rendering PlantUML", e);
        }
    }

    private static synchronized ExecutorService executor() {
        return executor;
    }

    /** タイムアウトした描画のスレッドは止められないため、以降は新しいスレッドで描画する。 */
    private static synchronized void replaceExecutor() {
        executor.shutdownNow();
        executor = newExecutor();
    }

    private static ExecutorService newExecutor() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "md2doc4j-plantuml");
            thread.setDaemon(true);
            return thread;
        });
    }
}
