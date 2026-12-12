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
// Node.js の vm（Node 固有のグローバルなし）で bundle を実行し、GraalJS 上での動作を素早く確認する。
// 使い方: node vm-test.mjs [flowchart|sequence|...]
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import vm from 'node:vm';

const bundle = readFileSync(process.env.MD2DOC4J_BUNDLE || new URL('./out/mermaid-bundle.js', import.meta.url), 'utf8');

const samples = {
  flowchart: 'flowchart TD\n  A[Markdown] --> B{md2doc4j}\n  B -->|変換| C[Word docx]\n  B --> D[(テンプレート)]\n',
  sequence: 'sequenceDiagram\n  participant U as ユーザー\n  participant C as CLI\n  U->>C: md2doc4j README.md\n  C-->>U: README.docx\n',
  class: 'classDiagram\n  class DiagramRenderer {\n    +name() String\n  }\n  DiagramRenderer <|.. GraalJsMermaidRenderer\n',
  state: 'stateDiagram-v2\n  [*] --> Parse\n  Parse --> Render\n  Render --> [*]\n',
  er: 'erDiagram\n  CUSTOMER ||--o{ ORDER : places\n',
  gantt: 'gantt\n  title 計画\n  dateFormat YYYY-MM-DD\n  section A\n  スパイク :a1, 2026-12-12, 7d\n',
  pie: 'pie title 内訳\n  "core" : 60\n  "mermaid" : 40\n',
  architecture: 'architecture-beta\n  group app(cloud)[App]\n  service cli(server)[CLI] in app\n  service core(database)[Core] in app\n  cli:R --> L:core\n',
  c4: 'C4Context\n  title T\n  Person(user, "U")\n  System(s, "S", "d")\n  Rel(user, s, "uses")\n',
  quadrant: 'quadrantChart\n  title P\n  x-axis Low --> High\n  y-axis Low --> High\n  A: [0.3, 0.6]\n',
};

const ctx = vm.createContext({
  console,
  __md2doc4jMeasureText: (text, family, size) => [text.length * size * 0.6, size * 0.8, size * 0.2],
});
try {
  vm.runInContext(bundle, ctx, { filename: 'mermaid-bundle.js' });
} catch (e) {
  console.log('LOAD ERROR ' + String(e.stack).split('\n').slice(0, 8).map((l) => l.slice(0, 300)).join('\n'));
  process.exit(1);
}

mkdirSync(new URL('./out/', import.meta.url), { recursive: true });
const names = process.argv.length > 2 ? process.argv.slice(2) : Object.keys(samples);
for (const name of names) {
  let done = false;
  let svg;
  let error;
  ctx.md2doc4jRender(samples[name], '{}').then((s) => { svg = s; done = true; }, (e) => { error = e; done = true; });
  for (let i = 0; i < 10000 && !done; i++) {
    await new Promise((r) => setImmediate(r));
    if (!done && !ctx.__md2doc4jRunTimers()) {
      await new Promise((r) => setImmediate(r));
    }
  }
  if (error) {
    const text = error && error.stack ? error.stack.split('\n').slice(0, 8).join('\n') : String(error);
    console.log(`${name}: ERROR ${text.split('\n').map((l) => (l.length > 300 ? l.slice(0, 300) + '...' : l)).join('\n')}`);
  } else if (!done) {
    console.log(`${name}: did not complete`);
  } else {
    writeFileSync(new URL(`./out/${name}.svg`, import.meta.url), svg);
    console.log(`${name}: OK ${svg.length} chars`);
  }
}
