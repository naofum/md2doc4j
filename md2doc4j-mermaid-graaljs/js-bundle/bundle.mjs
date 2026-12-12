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
// mermaid + DOM 代替を GraalJS で実行できる ES モジュールにまとめる。
// 図の種類ごとのコードは別チャンクに分割し、初めて使うときに読み込む（起動時間の短縮）。
// 使い方: npm install && npm run bundle
//   - src/main/resources/.../graaljs/mermaid/  … GraalJS 用（ESM・分割・圧縮）。リポジトリにコミットする
//   - out/mermaid-bundle.js                     … vm-test.mjs / bench.mjs 用（IIFE・単一ファイル）
//   MD2DOC4J_NO_MINIFY=1 で out/mermaid-bundle.debug.js（非圧縮 IIFE、プロファイル用）のみ生成する
import * as esbuild from 'esbuild';
import { mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';
import { collectLicenses } from './licenses.mjs';
import { patchPlugin } from './patches.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const resourceDir = resolve(here, '../src/main/resources/io/github/naofum/md2doc4j/mermaid/graaljs');
const moduleDir = resolve(resourceDir, 'mermaid');
const mermaidVersion = JSON.parse(readFileSync(resolve(here, 'node_modules/mermaid/package.json'), 'utf8')).version;
const profiling = process.env.MD2DOC4J_NO_MINIFY === '1';

// elkjs（EPL-2.0）は "layout: elk" 指定時のみ使われる。ライセンスを Apache-2.0 互換に保つため同梱しない。
// cssomnom は linkedom の style.sheet でのみ使われるため、軽量な代替（cssom-stub.mjs）に置き換える。
const stubPlugin = {
  name: 'md2doc4j-stubs',
  setup(build) {
    build.onResolve({ filter: /^cssomnom\/parse$/ }, () => ({ path: resolve(here, 'cssom-stub.mjs') }));
    // linkedom の canvas.cjs は require('canvas') が失敗した場合の代替を持つが、バンドルでは常に解決されるため明示する
    build.onResolve({ filter: /^canvas$/ }, () => ({ path: resolve(here, 'canvas-stub.mjs') }));
    build.onResolve({ filter: /^elkjs(\/.*)?$/ }, (args) => ({ path: args.path, namespace: 'stub' }));
    build.onLoad({ filter: /.*/, namespace: 'stub' }, (args) => ({
      contents: `export default function Unsupported() { throw new Error(${JSON.stringify(args.path + ' is not bundled in md2doc4j')}); }`,
      loader: 'js',
    }));
  },
};

const common = {
  bundle: true,
  platform: 'browser',
  target: 'es2022',
  legalComments: 'none',
  metafile: true,
  define: { 'process.env.NODE_ENV': '"production"', __MERMAID_VERSION__: JSON.stringify(mermaidVersion) },
  plugins: [stubPlugin, patchPlugin],
  logLevel: 'warning',
};
const iifeEntry = resolve(here, 'entry-iife.mjs');

mkdirSync(resolve(here, 'out'), { recursive: true });

if (profiling) {
  await esbuild.build({ ...common, entryPoints: [iifeEntry], format: 'iife', minify: false, keepNames: true, outfile: resolve(here, 'out/mermaid-bundle.debug.js') });
  console.log('out/mermaid-bundle.debug.js');
} else {
  rmSync(moduleDir, { recursive: true, force: true });
  // 1. DOM の代替（スクリプトとして最初に実行する）
  const shim = await esbuild.build({
    ...common,
    entryPoints: [resolve(here, 'shim.mjs')],
    format: 'iife',
    minify: true,
    outfile: resolve(moduleDir, 'shim.js'),
  });
  // 2. mermaid 本体（ES モジュール。図ごとのチャンクは import() で遅延読み込み）
  const result = await esbuild.build({
    ...common,
    entryPoints: [resolve(here, 'entry.mjs')],
    format: 'esm',
    splitting: true,
    minify: true,
    outdir: moduleDir,
    entryNames: 'mermaid-bundle',
    chunkNames: 'chunks/[name]-[hash]',
    outExtension: { '.js': '.mjs' },
  });
  const outputs = [...Object.entries(shim.metafile.outputs), ...Object.entries(result.metafile.outputs)]
    .filter(([k]) => /\.m?js$/.test(k));
  const total = outputs.reduce((sum, [, v]) => sum + v.bytes, 0);
  console.log(`${moduleDir}: ${outputs.length} files, ${(total / 1024).toFixed(0)} KB`);
  const metafile = { inputs: { ...shim.metafile.inputs, ...result.metafile.inputs } };
  writeFileSync(resolve(here, 'meta.json'), JSON.stringify(result.metafile));
  collectLicenses(metafile, resolve(resourceDir, 'THIRD-PARTY-NOTICES.txt'));

  // 3. 単一ファイル版（Node.js での確認用）
  await esbuild.build({ ...common, entryPoints: [iifeEntry], format: 'iife', minify: true, metafile: false, outfile: resolve(here, 'out/mermaid-bundle.js') });
}
