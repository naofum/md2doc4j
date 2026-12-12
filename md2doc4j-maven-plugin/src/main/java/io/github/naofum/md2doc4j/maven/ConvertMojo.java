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
package io.github.naofum.md2doc4j.maven;

import io.github.naofum.md2doc4j.ConversionResult;
import io.github.naofum.md2doc4j.Md2Docx;
import io.github.naofum.md2doc4j.Md2DocxConfig;
import io.github.naofum.md2doc4j.Md2DocxException;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Markdown ファイルを docx に一括変換する。
 */
@Mojo(name = "convert", defaultPhase = LifecyclePhase.GENERATE_RESOURCES, threadSafe = true)
public class ConvertMojo extends AbstractMojo {

    /** 変換元のディレクトリ。 */
    @Parameter(property = "md2doc4j.sourceDirectory", defaultValue = "${project.basedir}/docs")
    File sourceDirectory;

    /** 変換対象（sourceDirectory からの相対 glob）。 */
    @Parameter
    List<String> includes = List.of("**/*.md");

    /** 除外対象（sourceDirectory からの相対 glob）。 */
    @Parameter
    List<String> excludes = List.of();

    /** 出力先ディレクトリ。ディレクトリ構成は sourceDirectory と同じになる。 */
    @Parameter(property = "md2doc4j.outputDirectory", defaultValue = "${project.build.directory}/docx")
    File outputDirectory;

    /** テンプレート（.docx / .dotx）。 */
    @Parameter(property = "md2doc4j.template")
    File template;

    /** YAML の設定ファイル（スタイルの対応付けなど）。 */
    @Parameter(property = "md2doc4j.config")
    File config;

    /** 他の .md への相対リンクを .docx へのリンクにする（ディレクトリ単位で変換するため既定で有効）。 */
    @Parameter(property = "md2doc4j.markdownLinksToDocx", defaultValue = "true")
    boolean markdownLinksToDocx = true;

    /** 図の描画エンジン（graaljs / mmdc / none）。省略時は自動選択。 */
    @Parameter(property = "md2doc4j.diagramRenderer")
    String diagramRenderer;

    /** 図の描画結果のキャッシュ先。変更のない図は次回のビルドで描画し直さない。 */
    @Parameter(property = "md2doc4j.diagramCacheDirectory", defaultValue = "${project.build.directory}/md2doc4j-cache")
    File diagramCacheDirectory;

    /** 警告をエラーとして扱う。 */
    @Parameter(property = "md2doc4j.strict", defaultValue = "false")
    boolean strict;

    /** 実行をスキップする。 */
    @Parameter(property = "md2doc4j.skip", defaultValue = "false")
    boolean skip;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("md2doc4j: skipped");
            return;
        }
        Path source = sourceDirectory.toPath();
        if (!Files.isDirectory(source)) {
            getLog().info("md2doc4j: source directory not found, skipping: " + source);
            return;
        }
        List<Path> files = findFiles(source);
        Md2DocxConfig loaded;
        try {
            loaded = config != null ? Md2DocxConfig.load(config.toPath()) : Md2DocxConfig.defaults();
        } catch (Md2DocxException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
        if (loaded.markdownLinksToDocx() != markdownLinksToDocx) {
            loaded = loaded.withMarkdownLinksToDocx(markdownLinksToDocx);
        }
        Md2Docx converter = Md2Docx.builder()
                .template(template != null ? template.toPath() : null)
                .config(loaded)
                .diagramRenderer(diagramRenderer)
                .diagramCache(diagramCacheDirectory != null
                        ? Md2Docx.DiagramCache.directory(diagramCacheDirectory.toPath()) : Md2Docx.DiagramCache.memory())
                .strict(strict)
                .build();
        Path outDir = outputDirectory.toPath();
        for (Path file : files) {
            Path relative = source.relativize(file);
            String name = relative.getFileName().toString().replaceFirst("\\.(md|markdown)$", "") + ".docx";
            Path target = outDir.resolve(relative).resolveSibling(name);
            try {
                ConversionResult result = converter.convert(file, target);
                result.warnings().forEach(w -> getLog().warn(relative + ": " + w));
                getLog().info("md2doc4j: " + relative + " -> " + outDir.relativize(target));
            } catch (Md2DocxException e) {
                throw new MojoFailureException("Failed to convert " + file + ": " + e.getMessage(), e);
            }
        }
    }

    private List<Path> findFiles(Path source) throws MojoExecutionException {
        List<PathMatcher> includeMatchers = matchers(includes);
        List<PathMatcher> excludeMatchers = matchers(excludes);
        try (Stream<Path> paths = Files.walk(source)) {
            return paths.filter(Files::isRegularFile)
                    .filter(p -> {
                        Path relative = source.relativize(p);
                        return includeMatchers.stream().anyMatch(m -> m.matches(relative))
                                && excludeMatchers.stream().noneMatch(m -> m.matches(relative));
                    })
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new MojoExecutionException("Failed to scan " + source, e);
        }
    }

    private static List<PathMatcher> matchers(List<String> patterns) {
        return patterns.stream()
                .flatMap(p -> p.startsWith("**/")
                        // "**/*.md" を直下のファイルにも一致させる
                        ? Stream.of(p, p.substring(3))
                        : Stream.of(p))
                .map(p -> FileSystems.getDefault().getPathMatcher("glob:" + p))
                .collect(Collectors.toList());
    }
}
