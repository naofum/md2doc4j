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
import org.graalvm.polyglot.Value;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * フェーズ0: GraalJS が依存関係として動作することの確認。
 */
class GraalJsSmokeTest {

    @Test
    void evaluatesJavaScript() {
        try (Context context = Context.newBuilder("js")
                .option("engine.WarnInterpreterOnly", "false")
                .build()) {
            Value result = context.eval("js", "[1, 2, 3].map(x => x * 2).join(',')");
            assertThat(result.asString()).isEqualTo("2,4,6");
        }
    }

    @Test
    void isNotAvailableUntilMermaidBundleIsAdded() {
        GraalJsMermaidRenderer renderer = new GraalJsMermaidRenderer();
        assertThat(renderer.supports("mermaid")).isTrue();
        assertThat(renderer.isAvailable())
                .isEqualTo(GraalJsMermaidRenderer.class.getResource(GraalJsMermaidRenderer.MERMAID_BUNDLE) != null);
    }
}
