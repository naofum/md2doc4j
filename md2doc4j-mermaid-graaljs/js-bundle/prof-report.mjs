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
// node --cpu-prof の結果を関数ごとの自己時間・総時間で集計する。
// 使い方: node prof-report.mjs out/prof/<file>.cpuprofile [件数]
import { readFileSync } from 'node:fs';

const profile = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const limit = Number(process.argv[3] || 30);
const nodes = new Map(profile.nodes.map((n) => [n.id, n]));
const parent = new Map();
for (const n of profile.nodes) for (const c of n.children || []) parent.set(c, n.id);

const self = new Map();
const total = new Map();
const dt = profile.timeDeltas;
profile.samples.forEach((id, i) => {
  const ms = (dt[i] || 0) / 1000;
  const key = (n) => `${n.callFrame.functionName || '(anon)'} ${n.callFrame.url.split('/').pop()}:${n.callFrame.lineNumber + 1}`;
  const node = nodes.get(id);
  self.set(key(node), (self.get(key(node)) || 0) + ms);
  const seen = new Set();
  for (let cur = id; cur !== undefined; cur = parent.get(cur)) {
    const k = key(nodes.get(cur));
    if (!seen.has(k)) {
      seen.add(k);
      total.set(k, (total.get(k) || 0) + ms);
    }
  }
});
const print = (title, map) => {
  console.log(`--- ${title}`);
  [...map].sort((a, b) => b[1] - a[1]).slice(0, limit).forEach(([k, v]) => console.log(`${v.toFixed(0).padStart(7)} ms  ${k}`));
};
print('self', self);
print('total', total);
