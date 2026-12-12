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
// mermaid のソースに対する、動作を変えない高速化パッチ（GraalJS のインタプリタ実行向け）。
// 対象の文字列が見つからない場合（mermaid の更新など）は警告してパッチを適用しない。

const ASSIGN_START = 'var assignWithDepth = /* @__PURE__ */ __name((dst, src, { depth = 2 } = {}) => {';
const ASSIGN_END = '}, "assignWithDepth");';

// src/assignWithDepth.ts と同じ動作。forEach・分割代入・defineProperty を避けて、ループと代入で書き直したもの。
// 新しいキーの追加は代入で行う（__proto__ のみ defineProperty でプロトタイプ汚染を防ぐ）。
const ASSIGN_REPLACEMENT = `var md2doc4jDefine = (o, k, v) => {
  if (k === "__proto__") {
    Object.defineProperty(o, k, { value: v, writable: true, enumerable: true, configurable: true });
  } else {
    o[k] = v;
  }
};
var md2doc4jAssign = (dst, src, depth) => {
  if (Array.isArray(src)) {
    if (!Array.isArray(dst)) {
      for (let i = 0; i < src.length; i++) md2doc4jAssign(dst, src[i], depth);
      return dst;
    }
    for (let i = 0; i < src.length; i++) {
      if (!dst.includes(src[i])) dst.push(src[i]);
    }
    return dst;
  }
  if (dst === void 0 || dst === null || depth <= 0) {
    if (dst !== void 0 && dst !== null && typeof dst === "object" && typeof src === "object") {
      return Object.assign(dst, src);
    }
    return src;
  }
  if (src !== void 0 && src !== null && typeof dst === "object" && typeof src === "object") {
    const keys = Object.keys(src);
    for (let i = 0; i < keys.length; i++) {
      const key = keys[i];
      const srcValue = src[key];
      if (typeof srcValue === "object") {
        if (srcValue === null) continue;
        if (!Object.hasOwn(dst, key)) md2doc4jDefine(dst, key, void 0);
        if (dst[key] === void 0) dst[key] = Array.isArray(srcValue) ? [] : {};
        if (typeof dst[key] === "object") dst[key] = md2doc4jAssign(dst[key], srcValue, depth - 1);
      } else if (typeof dst[key] !== "object") {
        if (Object.hasOwn(dst, key)) {
          dst[key] = srcValue;
        } else {
          md2doc4jDefine(dst, key, srcValue);
        }
      }
    }
  }
  return dst;
};
var assignWithDepth = /* @__PURE__ */ __name((dst, src, options) => {
  const depth = options === void 0 || options.depth === void 0 ? 2 : options.depth;
  return md2doc4jAssign(dst, src, depth);
}, "assignWithDepth");`;

const patches = [
  {
    // esbuild の keepNames 用ヘルパー。関数ごとに defineProperty を呼ぶため読み込み・描画が遅くなる。
    // 関数名はデバッグ表示にしか使われないため何もしない関数に置き換える。
    file: /mermaid[\\/]dist[\\/]chunks[\\/]mermaid\.core[\\/]chunk-[^\\/]+\.mjs$/,
    name: '__name',
    apply(source) {
      const original = 'var __name = (target, value) => __defProp(target, "name", { value, configurable: true });';
      if (!source.includes(original)) return null;
      return source.replace(original, 'var __name = (target, value) => target;');
    },
  },
  {
    file: /mermaid[\\/]dist[\\/]chunks[\\/]mermaid\.core[\\/]chunk-[^\\/]+\.mjs$/,
    name: 'assignWithDepth',
    apply(source) {
      const start = source.indexOf(ASSIGN_START);
      if (start < 0) return null;
      const end = source.indexOf(ASSIGN_END, start);
      if (end < 0) return null;
      return source.slice(0, start) + ASSIGN_REPLACEMENT + source.slice(end + ASSIGN_END.length);
    },
  },
];

export const patchPlugin = {
  name: 'md2doc4j-patches',
  setup(build) {
    const applied = new Set();
    const seen = new Set();
    build.onLoad({ filter: /mermaid[\\/]dist[\\/].*\.mjs$/ }, async (args) => {
      const { readFile } = await import('node:fs/promises');
      let source = await readFile(args.path, 'utf8');
      let changed = false;
      for (const patch of patches) {
        if (!patch.file.test(args.path)) continue;
        seen.add(patch.name);
        if (applied.has(patch.name)) continue;
        const result = patch.apply(source);
        if (result !== null) {
          source = result;
          changed = true;
          applied.add(patch.name);
        }
      }
      return changed ? { contents: source, loader: 'js' } : undefined;
    });
    build.onEnd(() => {
      for (const patch of patches) {
        if (seen.has(patch.name) && !applied.has(patch.name)) {
          console.warn(`WARNING: patch "${patch.name}" was not applied (mermaid source changed?)`);
        }
      }
    });
  },
};
