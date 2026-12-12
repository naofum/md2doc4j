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
package io.github.naofum.md2doc4j.mermaid.cli;

import io.github.naofum.md2doc4j.spi.DiagramRenderException;
import io.github.naofum.md2doc4j.spi.DiagramRenderer;
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * mermaid-cli（{@code mmdc}）を外部プロセスとして実行して Mermaid 図を描画する。
 *
 * <p>コマンドはシステムプロパティ {@value #COMMAND_PROPERTY} で変更できる。
 * Node.js と {@code npm install -g @mermaid-js/mermaid-cli}、およびヘッドレスブラウザが必要。
 * ブラウザの場所は {@value #BROWSER_PROPERTY}（または環境変数 {@value #BROWSER_ENV}）で指定できる。</p>
 */
public final class MmdcMermaidRenderer implements DiagramRenderer {

    public static final String NAME = "mmdc";
    public static final String COMMAND_PROPERTY = "md2doc4j.mmdc.command";
    /** mmdc（puppeteer）が使うブラウザの実行ファイル（chrome-headless-shell など）。 */
    public static final String BROWSER_PROPERTY = "md2doc4j.mmdc.browser";
    /** {@link #BROWSER_PROPERTY} の代わりに使える環境変数。 */
    public static final String BROWSER_ENV = "MD2DOC4J_MMDC_BROWSER";

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");

    private volatile Boolean available;
    private volatile String version;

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
        return 10;
    }

    @Override
    public boolean isAvailable() {
        Boolean result = available;
        if (result == null) {
            result = checkAvailable();
            available = result;
        }
        return result;
    }

    private boolean checkAvailable() {
        try {
            Process process = new ProcessBuilder(command("--version"))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public String cacheKey() {
        String v = version;
        if (v == null) {
            v = runForOutput("--version");
            version = v == null ? "unknown" : v.strip();
        }
        return NAME + "/" + version;
    }

    private String runForOutput(String... args) {
        try {
            Process process = new ProcessBuilder(command(args)).redirectErrorStream(true).start();
            byte[] out = process.getInputStream().readAllBytes();
            if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return null;
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    @Override
    public RenderedDiagram render(DiagramRequest request) throws DiagramRenderException {
        Path workDir = null;
        try {
            workDir = Files.createTempDirectory("md2doc4j-mmdc");
            Path input = workDir.resolve("diagram.mmd");
            Path output = workDir.resolve("diagram.png");
            Path config = workDir.resolve("config.json");
            Path log = workDir.resolve("mmdc.log");
            Files.writeString(input, request.source(), StandardCharsets.UTF_8);
            Files.writeString(config, configJson(request), StandardCharsets.UTF_8);
            Path browser = browser();
            Path puppeteer = null;
            if (browser != null) {
                puppeteer = workDir.resolve("puppeteer.json");
                Files.writeString(puppeteer, puppeteerJson(browser), StandardCharsets.UTF_8);
            }

            Process process = new ProcessBuilder(command(arguments(request, input, output, config, puppeteer)))
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            if (!process.waitFor(request.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new DiagramRenderException("mmdc timed out after " + request.timeout());
            }
            if (process.exitValue() != 0 || !Files.exists(output)) {
                String message = Files.readString(log, StandardCharsets.UTF_8).strip();
                if (message.contains("Could not find chrome") || message.contains("Could not find Chrome")) {
                    message += System.lineSeparator()
                            + "mmdc needs a headless browser: run 'npx puppeteer browsers install chrome-headless-shell'"
                            + ", or set " + BROWSER_PROPERTY + " / " + BROWSER_ENV + " to the browser executable";
                }
                throw new DiagramRenderException("mmdc failed (exit " + process.exitValue() + "): " + message);
            }
            byte[] png = Files.readAllBytes(output);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                throw new DiagramRenderException("mmdc produced an unreadable PNG");
            }
            // -s 2 で2倍解像度にしているため、表示サイズは半分にする
            return new RenderedDiagram(png, null, Math.max(1, image.getWidth() / 2), Math.max(1, image.getHeight() / 2));
        } catch (IOException e) {
            throw new DiagramRenderException("Failed to run mmdc: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DiagramRenderException("Interrupted while running mmdc", e);
        } finally {
            deleteQuietly(workDir);
        }
    }

    /** mmdc の引数（PNG を 2 倍の解像度で出力する）。 */
    static String[] arguments(DiagramRequest request, Path input, Path output, Path config, Path puppeteer) {
        List<String> args = new ArrayList<>(List.of("-i", input.toString(), "-o", output.toString(), "-b", "white",
                "-s", "2", "-t", request.option(DiagramRequest.THEME, "default"), "-c", config.toString()));
        if (puppeteer != null) {
            args.add("-p");
            args.add(puppeteer.toString());
        }
        return args.toArray(String[]::new);
    }

    /**
     * 使うブラウザ（システムプロパティ {@value #BROWSER_PROPERTY}、なければ環境変数 {@value #BROWSER_ENV}）。
     * 指定がなければ {@code null}（puppeteer が自分でダウンロードしたブラウザを探す）。
     */
    static Path browser() {
        String value = System.getProperty(BROWSER_PROPERTY);
        if (value == null || value.isBlank()) {
            value = System.getenv(BROWSER_ENV);
        }
        return value == null || value.isBlank() ? null : Path.of(value.trim());
    }

    /** puppeteer の起動設定（mmdc の {@code -p}）。chrome-headless-shell なら headless: "shell" にする。 */
    static String puppeteerJson(Path browser) {
        String name = browser.getFileName() == null ? "" : browser.getFileName().toString().toLowerCase(Locale.ROOT);
        String headless = name.contains("headless-shell") ? "\"shell\"" : "true";
        return "{\"executablePath\":" + json(browser.toAbsolutePath().toString()) + ",\"headless\":" + headless + "}";
    }

    /**
     * mermaid の設定（mmdc の {@code -c}）。フォントの指定と、他の描画エンジンと同じ dagre レイアウトを使う。
     */
    static String configJson(DiagramRequest request) {
        String family = request.option(DiagramRequest.FONT_FAMILY, "sans-serif");
        String size = request.option(DiagramRequest.FONT_SIZE, "16");
        if (!size.matches("\\d+")) {
            size = "16";
        }
        return "{\"fontFamily\":" + json(family) + ",\"layout\":\"dagre\",\"htmlLabels\":false,"
                + "\"themeVariables\":{\"fontFamily\":" + json(family) + ",\"fontSize\":\"" + size + "px\"},"
                + "\"flowchart\":{\"htmlLabels\":false}}";
    }

    private static String json(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    private static List<String> command(String... args) {
        String executable = System.getProperty(COMMAND_PROPERTY, WINDOWS ? "mmdc.cmd" : "mmdc");
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.addAll(List.of(args));
        return command;
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // 一時ファイルの削除失敗は無視する
        }
    }
}
