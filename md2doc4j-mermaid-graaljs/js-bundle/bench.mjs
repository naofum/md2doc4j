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
// 速度計測・プロファイル用: 各図を繰り返し描画して時間を表示する。
// 使い方: MD2DOC4J_NO_MINIFY=1 node bundle.mjs && node --cpu-prof --cpu-prof-dir=out/prof bench.mjs [rounds] [bundle]
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const rounds = Number(process.argv[2] || 5);
const bundlePath = process.argv[3] || new URL('./out/mermaid-bundle.debug.js', import.meta.url);
const bundle = readFileSync(bundlePath, 'utf8');

const samples = {
  flowchart: 'flowchart TD\n  A[Markdown] --> B{md2doc4j}\n  B -->|変換| C[Word docx]\n  B --> D[(テンプレート)]\n',
  sequence: 'sequenceDiagram\n  participant U as ユーザー\n  participant C as CLI\n  U->>C: md2doc4j README.md\n  C-->>U: README.docx\n',
  class: 'classDiagram\n  class DiagramRenderer {\n    +name() String\n    +render(DiagramRequest) RenderedDiagram\n  }\n  DiagramRenderer <|.. GraalJsMermaidRenderer\n',
  state: 'stateDiagram-v2\n  [*] --> Parse\n  Parse --> Render\n  Render --> [*]\n',
  er: 'erDiagram\n  CUSTOMER ||--o{ ORDER : places\n  ORDER ||--|{ LINE_ITEM : contains\n',
};

let measureCalls = 0;
const ctx = vm.createContext({
  console: { log() {}, warn() {}, error() {}, info() {}, debug() {} },
  __md2doc4jMeasureText: (text, family, size) => {
    measureCalls++;
    return [text.length * size * 0.6, size * 0.8, size * 0.2];
  },
});
let t = performance.now();
vm.runInContext(bundle, ctx, { filename: 'mermaid-bundle.js' });
console.log(`load: ${Math.round(performance.now() - t)} ms`);

async function render(code) {
  let done = false;
  let error;
  ctx.md2doc4jRender(code, '{}').then(() => { done = true; }, (e) => { error = e; done = true; });
  while (!done) {
    await null;
    if (!done && !ctx.__md2doc4jRunTimers()) {
      await new Promise((r) => setImmediate(r));
    }
  }
  if (error) throw error;
}

for (let round = 1; round <= rounds; round++) {
  const parts = [];
  for (const [name, code] of Object.entries(samples)) {
    measureCalls = 0;
    t = performance.now();
    await render(code);
    parts.push(`${name}=${Math.round(performance.now() - t)}(${measureCalls})`);
  }
  console.log(`round ${round}: ${parts.join(' ')}`);
}
