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
// CSSStyleSheet（構築可能スタイルシート）の最小限の代替。mermaid は CSS 文字列を組み立てる用途にのみ使う。

class StyleDeclaration {
  constructor(body) {
    this._props = new Map();
    for (const decl of splitDeclarations(body)) {
      const i = decl.indexOf(':');
      if (i > 0) {
        this._props.set(decl.slice(0, i).trim(), decl.slice(i + 1).trim());
      }
    }
  }

  get length() {
    return this._props.size;
  }

  setProperty(name, value) {
    if (value === null || value === undefined || value === '') {
      this._props.delete(name);
    } else {
      this._props.set(name, String(value));
    }
  }

  getPropertyValue(name) {
    return this._props.get(name) || '';
  }

  removeProperty(name) {
    const v = this.getPropertyValue(name);
    this._props.delete(name);
    return v;
  }

  get cssText() {
    return [...this._props].map(([k, v]) => `${k}: ${v};`).join(' ');
  }
}

function splitDeclarations(body) {
  const out = [];
  let depth = 0;
  let quote = null;
  let current = '';
  for (const ch of body) {
    if (quote) {
      if (ch === quote) quote = null;
    } else if (ch === '"' || ch === "'") {
      quote = ch;
    } else if (ch === '(') {
      depth++;
    } else if (ch === ')') {
      depth--;
    } else if (ch === ';' && depth === 0) {
      out.push(current);
      current = '';
      continue;
    }
    current += ch;
  }
  if (current.trim() !== '') out.push(current);
  return out;
}

class StyleRule {
  constructor(text) {
    const open = text.indexOf('{');
    const close = text.lastIndexOf('}');
    if (open < 0 || close < open) {
      this.selectorText = text.trim();
      this.style = new StyleDeclaration('');
      this._raw = text.trim();
      return;
    }
    this.selectorText = text.slice(0, open).trim();
    const body = text.slice(open + 1, close);
    // @media などの入れ子ルールはそのまま保持する
    this._raw = this.selectorText.startsWith('@') ? text.trim() : null;
    this.style = new StyleDeclaration(this._raw ? '' : body);
  }

  get cssText() {
    if (this._raw) return this._raw;
    return `${this.selectorText} { ${this.style.cssText} }`;
  }
}

/** CSS テキストをトップレベルのルールに分割する。 */
function splitRules(css) {
  const rules = [];
  let depth = 0;
  let start = 0;
  let quote = null;
  const text = css.replace(/\/\*[\s\S]*?\*\//g, '');
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (quote) {
      if (ch === quote) quote = null;
    } else if (ch === '"' || ch === "'") {
      quote = ch;
    } else if (ch === '{') {
      depth++;
    } else if (ch === '}') {
      depth--;
      if (depth === 0) {
        rules.push(text.slice(start, i + 1).trim());
        start = i + 1;
      }
    }
  }
  return rules.filter((r) => r !== '');
}

class CSSStyleSheetPolyfill {
  constructor() {
    this._rules = [];
  }

  get cssRules() {
    return this._rules;
  }

  get rules() {
    return this._rules;
  }

  insertRule(text, index = 0) {
    this._rules.splice(index, 0, new StyleRule(text));
    return index;
  }

  deleteRule(index) {
    this._rules.splice(index, 1);
  }

  replaceSync(css) {
    this._rules = splitRules(String(css)).map((r) => new StyleRule(r));
  }

  replace(css) {
    this.replaceSync(css);
    return Promise.resolve(this);
  }
}

export function installCss(g) {
  if (typeof g.CSSStyleSheet !== 'function') {
    g.CSSStyleSheet = CSSStyleSheetPolyfill;
  }
}
