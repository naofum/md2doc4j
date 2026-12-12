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

class CssInlinerTest {

    @Test
    void rulesAreInlinedWithSpecificityAndImportance() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" id=\"d\"><style>"
                + "#d .edge{fill:none;}"
                + "path{fill:red;stroke:blue}"
                + "#d path.x{stroke:green!important}"
                + "</style>"
                + "<g><path class=\"edge x\" style=\"stroke:black\"/><path style=\"fill:yellow\"/></g></svg>";

        String out = CssInliner.inline(svg);

        assertThat(out).doesNotContain("<style");
        // .edge（ID+クラス）が path より優先、!important は style 属性より優先
        assertThat(out).contains("<path class=\"edge x\" style=\"fill:none;stroke:green;\"");
        // style 属性は通常の規則より優先
        assertThat(out).contains("style=\"fill:yellow;stroke:blue;\"");
    }

    @Test
    void specificityCountsIdsClassesAndTypes() {
        assertThat(CssInliner.specificity("#a .b span")).containsExactly(1, 1, 1);
        assertThat(CssInliner.specificity("[data-look=\"neo\"].c")).containsExactly(0, 2, 0);
        assertThat(CssInliner.specificity("g > rect")).containsExactly(0, 0, 2);
    }
}
