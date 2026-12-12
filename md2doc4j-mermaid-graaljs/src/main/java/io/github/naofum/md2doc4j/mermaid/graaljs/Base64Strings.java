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

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * ブラウザの {@code atob} / {@code btoa} と同じ変換（文字列は Latin-1 の「バイナリ文字列」）。
 */
final class Base64Strings {

    private Base64Strings() {
    }

    static String atob(String input) {
        String cleaned = input.replaceAll("[\\s]", "");
        int rem = cleaned.length() % 4;
        if (rem == 2) {
            cleaned += "==";
        } else if (rem == 3) {
            cleaned += "=";
        }
        return new String(Base64.getDecoder().decode(cleaned), StandardCharsets.ISO_8859_1);
    }

    static String btoa(String input) {
        for (int i = 0; i < input.length(); i++) {
            if (input.charAt(i) > 0xff) {
                throw new IllegalArgumentException("btoa: the string contains characters outside of the Latin1 range");
            }
        }
        return Base64.getEncoder().encodeToString(input.getBytes(StandardCharsets.ISO_8859_1));
    }
}
