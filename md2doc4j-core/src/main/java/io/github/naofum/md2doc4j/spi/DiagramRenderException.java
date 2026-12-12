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
package io.github.naofum.md2doc4j.spi;

/**
 * 図の描画に失敗したことを表す例外。
 */
public class DiagramRenderException extends Exception {

    private static final long serialVersionUID = 1L;

    public DiagramRenderException(String message) {
        super(message);
    }

    public DiagramRenderException(String message, Throwable cause) {
        super(message, cause);
    }
}
