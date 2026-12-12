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
// <style> 要素の CSS ルールから、要素に適用される値を求める（詳細度は考慮せず、後勝ち）。
// GraalJS のインタプリタ実行では linkedom の matches（毎回セレクターを解析する）が重いため、
// ルールは一度だけ解析し、mermaid が使う範囲のセレクターを自前で照合する。

const TRACKED = ['text-anchor', 'font-size', 'font-family', 'font-weight', 'font-style', 'display'];
const NEVER = () => false;
const parsedCache = new Map();
const svgCache = new WeakMap();

// ---- セレクター ----------------------------------------------------------

/**
 * セレクターを右から照合する関数にする。解釈できない構文は「一致しない」とする。
 * 対応: 型 / * / #id / .class / [attr] / [attr=v] / [attr~=v] / [attr^=v] / [attr$=v] / [attr*=v]
 *       結合子: 子孫（空白） / 子（>） / 隣接（+） / 一般兄弟（~）
 */
export function compileSelector(selector) {
  const parts = tokenize(selector.trim());
  if (!parts) return NEVER;
  // parts: [compound, combinator, compound, ...]
  const compounds = [];
  const combinators = [];
  for (let i = 0; i < parts.length; i++) {
    if (i % 2 === 0) compounds.push(compileCompound(parts[i]));
    else combinators.push(parts[i]);
  }
  if (compounds.some((c) => c === NEVER)) return NEVER;
  return (el) => matchFrom(el, compounds, combinators, compounds.length - 1);
}

function matchFrom(el, compounds, combinators, index) {
  if (!compounds[index](el)) return false;
  if (index === 0) return true;
  const combinator = combinators[index - 1];
  if (combinator === ' ') {
    for (let p = parentElement(el); p; p = parentElement(p)) {
      if (matchFrom(p, compounds, combinators, index - 1)) return true;
    }
    return false;
  }
  if (combinator === '>') {
    const p = parentElement(el);
    return p ? matchFrom(p, compounds, combinators, index - 1) : false;
  }
  if (combinator === '+') {
    const s = previousElement(el);
    return s ? matchFrom(s, compounds, combinators, index - 1) : false;
  }
  if (combinator === '~') {
    for (let s = previousElement(el); s; s = previousElement(s)) {
      if (matchFrom(s, compounds, combinators, index - 1)) return true;
    }
    return false;
  }
  return false;
}

function parentElement(el) {
  const p = el.parentNode;
  return p && p.nodeType === 1 ? p : null;
}

function previousElement(el) {
  let s = el.previousSibling;
  while (s && s.nodeType !== 1) s = s.previousSibling;
  return s || null;
}

/** 複合セレクターと結合子に分割する。疑似クラスなど未対応の構文があれば null。 */
function tokenize(s) {
  const parts = [];
  let current = '';
  let i = 0;
  let pendingCombinator = null;
  const flush = () => {
    if (current !== '') {
      if (parts.length > 0) parts.push(pendingCombinator || ' ');
      parts.push(current);
      current = '';
      pendingCombinator = null;
    }
  };
  while (i < s.length) {
    const ch = s[i];
    if (ch === '[') {
      const end = s.indexOf(']', i);
      if (end < 0) return null;
      current += s.slice(i, end + 1);
      i = end + 1;
    } else if (ch === ' ' || ch === '\t' || ch === '\n') {
      flush();
      i++;
    } else if (ch === '>' || ch === '+' || ch === '~') {
      flush();
      pendingCombinator = ch;
      i++;
    } else if (ch === ':' || ch === '(' || ch === ',') {
      return null;
    } else {
      current += ch;
      i++;
    }
  }
  flush();
  return parts.length > 0 && parts.length % 2 === 1 ? parts : null;
}

function compileCompound(text) {
  const tests = [];
  const re = /([#.])([\w-]+)|\[([\w-]+)(?:([~^$*|]?=)\s*(?:"([^"]*)"|'([^']*)'|([^\]\s]*)))?\]|^([\w-]+|\*)/g;
  let consumed = 0;
  let m;
  while ((m = re.exec(text)) !== null) {
    if (m.index !== consumed) return NEVER;
    consumed = re.lastIndex;
    if (m[1] === '#') {
      const id = m[2];
      tests.push((el) => el.getAttribute('id') === id);
    } else if (m[1] === '.') {
      const cls = m[2];
      tests.push((el) => hasClass(el, cls));
    } else if (m[3] !== undefined) {
      const name = m[3];
      const op = m[4];
      const value = m[5] ?? m[6] ?? m[7] ?? '';
      tests.push(attributeTest(name, op, value));
    } else if (m[8] !== undefined && m[8] !== '*') {
      const tag = m[8].toLowerCase();
      tests.push((el) => (el.localName || el.tagName || '').toLowerCase() === tag);
    }
  }
  if (consumed !== text.length) return NEVER;
  return (el) => {
    for (const t of tests) if (!t(el)) return false;
    return true;
  };
}

function hasClass(el, cls) {
  const value = el.getAttribute('class');
  if (!value) return false;
  if (value === cls) return true;
  return (' ' + value.replace(/\s+/g, ' ') + ' ').includes(' ' + cls + ' ');
}

function attributeTest(name, op, value) {
  return (el) => {
    const v = el.getAttribute(name);
    if (v === null || v === undefined) return false;
    switch (op) {
      case undefined: return true;
      case '=': return v === value;
      case '~=': return v.split(/\s+/).includes(value);
      case '^=': return v.startsWith(value);
      case '$=': return v.endsWith(value);
      case '*=': return v.includes(value);
      case '|=': return v === value || v.startsWith(value + '-');
      default: return false;
    }
  };
}

// ---- ルール ------------------------------------------------------------

/** CSS テキストを解析し、プロパティごとのルール一覧（出現順）にする。 */
function parseRules(css) {
  const byProp = {};
  for (const p of TRACKED) byProp[p] = [];
  const text = css.replace(/\/\*[\s\S]*?\*\//g, '');
  let depth = 0;
  let start = 0;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (ch === '{') {
      depth++;
    } else if (ch === '}') {
      depth--;
      if (depth === 0) {
        const block = text.slice(start, i + 1);
        start = i + 1;
        const open = block.indexOf('{');
        const selectorText = block.slice(0, open).trim();
        if (selectorText.startsWith('@')) continue;
        const decls = {};
        for (const decl of block.slice(open + 1, -1).split(';')) {
          const c = decl.indexOf(':');
          if (c < 0) continue;
          const name = decl.slice(0, c).trim();
          if (TRACKED.includes(name)) {
            decls[name] = decl.slice(c + 1).replace(/!important/, '').trim();
          }
        }
        const props = Object.keys(decls);
        if (props.length === 0) continue;
        for (const s of selectorText.split(',')) {
          const match = compileSelector(s);
          if (match === NEVER) continue;
          for (const p of props) byProp[p].push({ match, value: decls[p] });
        }
      }
    }
  }
  return byProp;
}

/** 要素が属する最も外側の svg 要素。 */
function outermostSvg(el) {
  let svg = null;
  for (let e = el; e && e.nodeType === 1; e = e.parentNode) {
    if ((e.localName || e.tagName || '').toLowerCase() === 'svg') svg = e;
  }
  return svg;
}

function styleElements(svg) {
  const result = [];
  // mermaid は style を svg 直下に置く
  for (let c = svg.firstChild; c; c = c.nextSibling) {
    if (c.nodeType === 1 && (c.localName || c.tagName || '').toLowerCase() === 'style') result.push(c);
  }
  return result;
}

function rulesFor(el) {
  const svg = outermostSvg(el);
  if (!svg) return null;
  const styles = styleElements(svg);
  if (styles.length === 0) return null;
  const texts = styles.map((s) => s.textContent || '');
  const key = texts.map((t) => t.length + ':' + t.slice(0, 32)).join('|');
  const cached = svgCache.get(svg);
  if (cached && cached.key === key) return cached.rules;

  const merged = {};
  for (const p of TRACKED) merged[p] = [];
  for (const css of texts) {
    let parsed = parsedCache.get(css);
    if (!parsed) {
      parsed = parseRules(css);
      parsedCache.set(css, parsed);
      if (parsedCache.size > 64) parsedCache.delete(parsedCache.keys().next().value);
    }
    for (const p of TRACKED) merged[p].push(...parsed[p]);
  }
  svgCache.set(svg, { key, rules: merged });
  return merged;
}

/** CSS ルールによって要素自身に指定された値（継承は含まない）。 */
export function ruleValue(el, prop) {
  if (!el || el.nodeType !== 1 || !el.getAttribute) return null;
  const rules = rulesFor(el);
  if (!rules) return null;
  const list = rules[prop];
  for (let i = list.length - 1; i >= 0; i--) {
    if (list[i].match(el)) return list[i].value;
  }
  return null;
}
