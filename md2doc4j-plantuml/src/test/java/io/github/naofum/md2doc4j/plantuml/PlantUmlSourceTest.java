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

import io.github.naofum.md2doc4j.spi.DiagramRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlantUmlSourceTest {

    @Test
    void wrapsSourceWithoutStartLineAndUsesSmetana() {
        PlantUmlSource source = PlantUmlSource.prepare(new DiagramRequest("plantuml", "A -> B\n"), false);

        assertThat(source.text()).isEqualTo("@startuml\n!pragma layout smetana\nA -> B\n\n@enduml\n");
        assertThat(source.userLine(2)).isEqualTo(1);
        assertThat(source.userLine(1)).isZero();
    }

    @Test
    void insertsSettingsAfterStartLineAndKeepsDiagramSettings() {
        DiagramRequest request = new DiagramRequest("plantuml", "' comment\n@startmindmap\n!theme plain\n* root\n@endmindmap",
                null, Map.of("plantuml.theme", "cerulean", "plantuml.fontFamily", "Meiryo",
                        "plantuml.fontSize", "14"));

        PlantUmlSource source = PlantUmlSource.prepare(request, true);

        assertThat(source.text()).isEqualTo("' comment\n@startmindmap\n!pragma layout smetana\n"
                + "skinparam defaultFontName Meiryo\nskinparam defaultFontSize 14\nscale 2\n"
                + "!theme plain\n* root\n@endmindmap\n");
        // 図の中の !theme があるため、設定のテーマは差し込まない
        assertThat(source.text()).doesNotContain("cerulean");
        assertThat(source.userLine(1)).isEqualTo(2);
        assertThat(source.userLine(6)).isEqualTo(3);
        assertThat(source.userLine(3)).isZero();
    }

    @Test
    void dotLayoutAndExplicitPragmaAreRespected() {
        DiagramRequest dot = new DiagramRequest("plantuml", "@startuml\nA -> B\n@enduml", null,
                Map.of("plantuml.layout", "dot"));
        assertThat(PlantUmlSource.prepare(dot, false).text()).doesNotContain("!pragma layout");

        DiagramRequest pragma = new DiagramRequest("plantuml", "@startuml\n!pragma layout elk\nA -> B\n@enduml");
        assertThat(PlantUmlSource.prepare(pragma, false).text()).doesNotContain("smetana");
    }
}
