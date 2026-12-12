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
// linkedom などの読み込み時に必要な API。shim.mjs の最初に import する。
installBase64(globalThis);
installStructuredClone(globalThis);

function installStructuredClone(g) {
  if (typeof g.structuredClone === 'function') {
    return;
  }
  const clone = (value, seen) => {
    if (value === null || typeof value !== 'object') return value;
    if (seen.has(value)) return seen.get(value);
    let out;
    if (value instanceof Date) {
      out = new Date(value.getTime());
    } else if (value instanceof RegExp) {
      out = new RegExp(value.source, value.flags);
    } else if (value instanceof Map) {
      out = new Map();
      seen.set(value, out);
      value.forEach((v, k) => out.set(clone(k, seen), clone(v, seen)));
      return out;
    } else if (value instanceof Set) {
      out = new Set();
      seen.set(value, out);
      value.forEach((v) => out.add(clone(v, seen)));
      return out;
    } else if (ArrayBuffer.isView(value)) {
      out = value.slice();
    } else if (Array.isArray(value)) {
      out = [];
      seen.set(value, out);
      for (const v of value) out.push(clone(v, seen));
      return out;
    } else {
      out = {};
      seen.set(value, out);
      for (const k of Object.keys(value)) out[k] = clone(value[k], seen);
      return out;
    }
    seen.set(value, out);
    return out;
  };
  g.structuredClone = (value) => clone(value, new Map());
}

function installBase64(g) {
  // Java 側が用意していれば使う（GraalJS のインタプリタでは JS 実装が遅い）
  if (typeof g.atob !== 'function' && typeof g.__md2doc4jAtob === 'function') {
    const decode = g.__md2doc4jAtob;
    g.atob = (input) => decode(String(input));
  }
  if (typeof g.btoa !== 'function' && typeof g.__md2doc4jBtoa === 'function') {
    const encode = g.__md2doc4jBtoa;
    g.btoa = (input) => encode(String(input));
  }
  const chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  if (typeof g.btoa !== 'function') {
    g.btoa = (input) => {
      const s = String(input);
      let out = '';
      for (let i = 0; i < s.length; i += 3) {
        const a = s.charCodeAt(i);
        const b = s.charCodeAt(i + 1);
        const c = s.charCodeAt(i + 2);
        const n = (a << 16) | ((b || 0) << 8) | (c || 0);
        out += chars[(n >> 18) & 63] + chars[(n >> 12) & 63]
          + (i + 1 < s.length ? chars[(n >> 6) & 63] : '=') + (i + 2 < s.length ? chars[n & 63] : '=');
      }
      return out;
    };
  }
  if (typeof g.atob !== 'function') {
    g.atob = (input) => {
      const s = String(input).replace(/[^A-Za-z0-9+/]/g, '');
      let out = '';
      let buffer = 0;
      let bits = 0;
      for (const ch of s) {
        buffer = (buffer << 6) | chars.indexOf(ch);
        bits += 6;
        if (bits >= 8) {
          bits -= 8;
          out += String.fromCharCode((buffer >> bits) & 0xff);
        }
      }
      return out;
    };
  }
}
