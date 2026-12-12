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
// 指定した行の関数を呼び出している関数を、時間の多い順に表示する。
// 使い方: node prof-callers.mjs <file.cpuprofile> <行番号> [遡る段数]
import { readFileSync } from 'node:fs';

const profile = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const line = Number(process.argv[3]);
const depth = Number(process.argv[4] || 3);
const nodes = new Map(profile.nodes.map((n) => [n.id, n]));
const parent = new Map();
for (const n of profile.nodes) for (const c of n.children || []) parent.set(c, n.id);
const key = (n) => `${n.callFrame.functionName || '(anon)'}:${n.callFrame.lineNumber + 1}`;

const time = new Map();
profile.samples.forEach((id, i) => {
  const ms = (profile.timeDeltas[i] || 0) / 1000;
  const chain = [];
  for (let cur = id; cur !== undefined; cur = parent.get(cur)) chain.push(nodes.get(cur));
  const idx = chain.findIndex((n) => n.callFrame.lineNumber + 1 === line);
  if (idx < 0) return;
  // 再帰呼び出しを飛ばして、外側の呼び出し元を集める
  let j = idx;
  while (j + 1 < chain.length && chain[j + 1].callFrame.lineNumber + 1 === line) j++;
  const callers = chain.slice(j + 1, j + 1 + depth).map(key).join(' <- ');
  time.set(callers, (time.get(callers) || 0) + ms);
});
[...time].sort((a, b) => b[1] - a[1]).slice(0, 15).forEach(([k, v]) => console.log(`${v.toFixed(0).padStart(6)} ms  ${k}`));
