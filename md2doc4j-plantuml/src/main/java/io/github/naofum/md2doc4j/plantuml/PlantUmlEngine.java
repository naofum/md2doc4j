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
import io.github.naofum.md2doc4j.spi.DiagramRequest;
import io.github.naofum.md2doc4j.spi.RenderedDiagram;
import net.sourceforge.plantuml.BlockUml;
import net.sourceforge.plantuml.FileFormat;
import net.sourceforge.plantuml.FileFormatOption;
import net.sourceforge.plantuml.SourceStringReader;
import net.sourceforge.plantuml.core.Diagram;
import net.sourceforge.plantuml.error.PSystemError;
import net.sourceforge.plantuml.version.Version;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PlantUML の API を呼ぶ部分。PlantUML の jar がない環境で {@link PlantUmlRenderer} を読み込んでも失敗しないよう、
 * PlantUML のクラスはこのクラスからだけ参照する。
 */
final class PlantUmlEngine {

    private static final Pattern SVG_SIZE = Pattern.compile(
            "<svg\\b[^>]*?\\bwidth=\"([0-9.]+)(?:px)?\"[^>]*?\\bheight=\"([0-9.]+)(?:px)?\"");
    private static final String WARM_UP = "@startuml\n!pragma layout smetana\nA -> B\n@enduml\n";

    private PlantUmlEngine() {
    }

    static String version() {
        return Version.versionString();
    }

    static void warmUp() throws IOException {
        new SourceStringReader(WARM_UP).outputImage(new ByteArrayOutputStream(),
                new FileFormatOption(FileFormat.SVG, false));
    }

    static RenderedDiagram render(DiagramRequest request) throws DiagramRenderException, IOException {
        PlantUmlSource svgSource = PlantUmlSource.prepare(request, false);
        SourceStringReader reader = new SourceStringReader(svgSource.text());
        List<BlockUml> blocks = reader.getBlocks();
        if (blocks.isEmpty()) {
            throw new DiagramRenderException("No PlantUML diagram found (@startuml ... @enduml)");
        }
        Diagram diagram = blocks.get(0).getDiagram();
        if (diagram instanceof PSystemError error) {
            throw syntaxError(error, svgSource);
        }
        // false: SVG・PNG に図のソース（メタデータ）を埋め込まない
        ByteArrayOutputStream svgOut = new ByteArrayOutputStream();
        reader.outputImage(svgOut, 0, new FileFormatOption(FileFormat.SVG, false));
        String svg = PlantUmlSvg.forWord(svgOut.toString(StandardCharsets.UTF_8));

        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        new SourceStringReader(PlantUmlSource.prepare(request, true).text())
                .outputImage(pngOut, 0, new FileFormatOption(FileFormat.PNG, false));
        byte[] png = pngOut.toByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null) {
            throw new DiagramRenderException("PlantUML produced an unreadable PNG");
        }
        // 表示の大きさは SVG（96 dpi）の大きさ。なければ PNG の倍率から求める
        int width = image.getWidth() / PlantUmlSource.PNG_SCALE;
        int height = image.getHeight() / PlantUmlSource.PNG_SCALE;
        Matcher m = SVG_SIZE.matcher(svg);
        if (m.find()) {
            width = (int) Math.ceil(Double.parseDouble(m.group(1)));
            height = (int) Math.ceil(Double.parseDouble(m.group(2)));
        }
        return new RenderedDiagram(png, svg, Math.max(1, width), Math.max(1, height));
    }

    private static DiagramRenderException syntaxError(PSystemError error, PlantUmlSource source) {
        String message = error.getFirstError() != null ? error.getFirstError().getError() : "Syntax error";
        int line = error.getLineLocation() != null ? source.userLine(error.getLineLocation().getPosition()) : 0;
        return new DiagramRenderException("PlantUML syntax error" + (line > 0 ? " at line " + line : "")
                + ": " + message);
    }
}
