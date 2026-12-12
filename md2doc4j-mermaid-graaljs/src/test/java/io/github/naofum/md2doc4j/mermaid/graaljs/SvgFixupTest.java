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

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SvgFixupTest {

    private static final String NS = "xmlns=\"http://www.w3.org/2000/svg\"";

    @Test
    void rgbaInCssBecomesHexWithOpacity() {
        String css = SvgFixup.fixCss(".a{fill:rgba(255, 0, 0, 0.5);stroke:hsl(120, 100%, 25%)}");
        assertThat(css).isEqualTo(".a{fill:#ff0000;fill-opacity:0.5;stroke:#008000;}");
    }

    @Test
    void invalidColorsAndUnsupportedFiltersAreRemoved() {
        assertThat(SvgFixup.fixCss(".a{fill:hsl(240, 100%, NaN%);color:red}")).isEqualTo(".a{color:red}");
        assertThat(SvgFixup.fixCss(".a{filter:brightness(120%);fill:red}")).isEqualTo(".a{fill:red}");
        assertThat(SvgFixup.fixCss(".a{filter:url(#f)}")).isEqualTo(".a{filter:url(#f)}");
    }

    @Test
    void colorAttributesAreConverted() throws Exception {
        String svg = SvgFixup.fix("<svg " + NS + " viewBox=\"0 0 1 1\">"
                + "<rect width=\"1\" height=\"1\" fill=\"rgba(0, 0, 255, 0.25)\" stroke=\"hsl(0, 0%, NaN%)\"/></svg>");
        assertThat(svg).contains("fill=\"#0000ff\"").contains("fill-opacity=\"0.25\"").doesNotContain("stroke=");
    }

    @Test
    void autoStartReverseMarkerUsedAtStartIsCloned() throws Exception {
        String svg = SvgFixup.fix("<svg " + NS + " viewBox=\"0 0 10 10\"><defs>"
                + "<marker id=\"m\" orient=\"auto-start-reverse\" refX=\"5\" refY=\"2\"><path d=\"M0 0L4 2L0 4z\"/></marker>"
                + "</defs><line x1=\"0\" y1=\"0\" x2=\"9\" y2=\"0\" marker-start=\"url(#m)\" marker-end=\"url(#m)\"/></svg>");
        assertThat(svg).doesNotContain("auto-start-reverse")
                .contains("id=\"m-md2doc4j-start\"")
                .contains("marker-start=\"url(#m-md2doc4j-start)\"")
                .contains("marker-end=\"url(#m)\"")
                .contains("rotate(180 5 2)");
    }
}
