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
// バンドルに含まれた npm パッケージのライセンスを集約し、互換性を確認する。
// bundle.mjs の最後に実行される（単独では: npm run licenses）。
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const ALLOWED = /^(MIT|ISC|BSD-2-Clause|BSD-3-Clause|Apache-2\.0|0BSD|Unlicense|CC0-1\.0|\(MPL-2\.0 OR Apache-2\.0\)|Apache-2\.0 OR MPL-2\.0)$/;
// package.json に license がないパッケージ（同梱のライセンスファイルで確認済み）
const KNOWN = { khroma: 'MIT' };

export function collectLicenses(metafile, outFile) {
  const packages = new Map();
  for (const input of Object.keys(metafile.inputs)) {
    const m = /node_modules\/((?:@[^/]+\/)?[^/]+)/.exec(input.replace(/\\/g, '/'));
    if (m) {
      packages.set(m[1], resolve(here, 'node_modules', m[1]));
    }
  }
  const lines = [
    'md2doc4j-mermaid-graaljs bundles the following third-party JavaScript packages',
    '(mermaid/mermaid-bundle.mjs, mermaid/shim.js and mermaid/chunks/*.mjs). Each',
    'package is distributed under its own license below.',
    '',
  ];
  const problems = [];
  for (const [name, dir] of [...packages].sort(([a], [b]) => a.localeCompare(b))) {
    const pkg = JSON.parse(readFileSync(resolve(dir, 'package.json'), 'utf8'));
    const declared = typeof pkg.license === 'string' ? pkg.license : (pkg.license || pkg.licenses) && JSON.stringify(pkg.license || pkg.licenses);
    const license = declared || KNOWN[name] || 'UNKNOWN';
    if (!ALLOWED.test(license)) {
      problems.push(`${name}@${pkg.version}: ${license}`);
    }
    const licenseFile = readdirSync(dir).find((f) => /^(licen[sc]e|copying)(\.|$)/i.test(f));
    lines.push('='.repeat(78), `${name} ${pkg.version} (${license})`, '='.repeat(78));
    if (licenseFile && existsSync(resolve(dir, licenseFile))) {
      lines.push(readFileSync(resolve(dir, licenseFile), 'utf8').trim());
    } else {
      lines.push(`License: ${license} (no license file in package)`);
    }
    lines.push('');
  }
  writeFileSync(outFile, lines.join('\n'));
  console.log(`${packages.size} packages written to ${outFile}`);
  if (problems.length > 0) {
    throw new Error('Packages with licenses not allowed for md2doc4j:\n  ' + problems.join('\n  '));
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const metafile = JSON.parse(readFileSync(resolve(here, 'meta.json'), 'utf8'));
  collectLicenses(metafile, resolve(here, '../src/main/resources/io/github/naofum/md2doc4j/mermaid/graaljs/THIRD-PARTY-NOTICES.txt'));
}
