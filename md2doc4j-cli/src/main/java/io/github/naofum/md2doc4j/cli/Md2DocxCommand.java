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
package io.github.naofum.md2doc4j.cli;

import io.github.naofum.md2doc4j.ConversionResult;
import io.github.naofum.md2doc4j.Md2Docx;
import io.github.naofum.md2doc4j.Md2DocxConfig;
import io.github.naofum.md2doc4j.Md2DocxException;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * md2doc4j のコマンドライン。
 *
 * <p>終了コード: 0 = 成功、1 = 変換失敗、2 = 引数誤り。</p>
 */
@Command(name = "md2doc4j", mixinStandardHelpOptions = true, versionProvider = Md2DocxCommand.Version.class,
        description = "Converts Markdown (GFM) files to Word docx.")
public final class Md2DocxCommand implements Callable<Integer> {

    /** jar のマニフェストの Implementation-Version（IDE などで実行した場合は "development"）。 */
    static final class Version implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            String version = Md2DocxCommand.class.getPackage().getImplementationVersion();
            return new String[] {"md2doc4j " + (version != null ? version : "development"),
                    "Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")"};
        }
    }

    static final int EXIT_OK = 0;
    static final int EXIT_FAILURE = 1;
    static final int EXIT_USAGE = 2;

    @Parameters(arity = "1..*", paramLabel = "<input.md>", description = "Markdown files to convert.")
    List<Path> inputs;

    @Option(names = {"-o", "--output"}, paramLabel = "<file|dir>",
            description = "Output file, or directory when multiple inputs are given. "
                    + "Defaults to the input path with a .docx extension.")
    Path output;

    @Option(names = {"-t", "--template"}, paramLabel = "<file>", description = "Template file (.docx / .dotx).")
    Path template;

    @Option(names = {"-c", "--config"}, paramLabel = "<file>",
            description = "YAML config file (style mapping, alert labels, link options).")
    Path config;

    @Option(names = "--md-links-to-docx",
            description = "Rewrite relative links to other .md files into links to .docx files.")
    boolean markdownLinksToDocx;

    @Option(names = "--diagram-renderer", paramLabel = "<name>",
            description = "Diagram renderer: graaljs, mmdc, plantuml or none. By default each diagram language "
                    + "(mermaid, plantuml) uses the best available renderer.")
    String diagramRenderer;

    @Option(names = "--diagram-cache", paramLabel = "<dir>",
            description = "Directory to cache rendered diagrams. Unchanged diagrams are not rendered again.")
    Path diagramCache;

    @Option(names = "--strict", description = "Treat warnings as errors.")
    boolean strict;

    public static void main(String[] args) {
        System.exit(execute(args));
    }

    static int execute(String... args) {
        CommandLine commandLine = new CommandLine(new Md2DocxCommand());
        commandLine.setParameterExceptionHandler((ex, a) -> {
            ex.getCommandLine().getErr().println(ex.getMessage());
            ex.getCommandLine().usage(ex.getCommandLine().getErr());
            return EXIT_USAGE;
        });
        return commandLine.execute(args);
    }

    @Override
    public Integer call() {
        if (template != null && !Files.isRegularFile(template)) {
            System.err.println("Template not found: " + template);
            return EXIT_USAGE;
        }
        boolean multiple = inputs.size() > 1;
        if (multiple && output != null && Files.isRegularFile(output)) {
            System.err.println("--output must be a directory when multiple inputs are given");
            return EXIT_USAGE;
        }
        Md2DocxConfig loaded;
        try {
            loaded = config != null ? Md2DocxConfig.load(config) : Md2DocxConfig.defaults();
        } catch (Md2DocxException e) {
            System.err.println("ERROR: " + e.getMessage());
            return EXIT_USAGE;
        }
        if (markdownLinksToDocx && !loaded.markdownLinksToDocx()) {
            loaded = loaded.withMarkdownLinksToDocx(true);
        }
        Md2Docx converter = Md2Docx.builder()
                .template(template)
                .config(loaded)
                .diagramRenderer(diagramRenderer)
                .diagramCache(diagramCache != null
                        ? Md2Docx.DiagramCache.directory(diagramCache) : Md2Docx.DiagramCache.memory())
                .strict(strict)
                .build();
        int exitCode = EXIT_OK;
        for (Path input : inputs) {
            Path target = outputFor(input, multiple);
            try {
                ConversionResult result = converter.convert(input, target);
                result.warnings().forEach(w -> System.err.println("WARN: " + input + ": " + w));
            } catch (Md2DocxException e) {
                System.err.println("ERROR: " + input + ": " + e.getMessage());
                exitCode = EXIT_FAILURE;
            }
        }
        return exitCode;
    }

    private Path outputFor(Path input, boolean multiple) {
        String fileName = input.getFileName().toString().replaceFirst("\\.(md|markdown)$", "") + ".docx";
        if (output == null) {
            Path parent = input.toAbsolutePath().getParent();
            return parent.resolve(fileName);
        }
        if (multiple || Files.isDirectory(output)) {
            return output.resolve(fileName);
        }
        return output;
    }
}
