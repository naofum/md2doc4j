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
// ブラウザ API の最小限の代替を用意する。mermaid より先に評価される必要があるため、entry.mjs の先頭で import する。
import './polyfills.mjs';
import { parseHTML } from 'linkedom';
import { installGeometry } from './geometry.mjs';
import { installTimers } from './timers.mjs';
import { installCss } from './css.mjs';

const { window, document } = parseHTML('<!doctype html><html><head></head><body></body></html>');

const g = globalThis;
g.window = g;
g.self = g;
g.document = document;

// linkedom の window は Proxy で、プロパティを列挙できないため名前を明示してコピーする
const DOM_NAMES = [
  'Node', 'Element', 'HTMLElement', 'SVGElement', 'Text', 'Comment', 'CharacterData', 'DocumentFragment',
  'Document', 'HTMLDocument', 'DocumentType', 'DOMParser', 'Attr', 'NodeList', 'HTMLCollection', 'NamedNodeMap',
  'Event', 'CustomEvent', 'EventTarget', 'NodeFilter', 'MutationObserver', 'Range', 'TreeWalker', 'ShadowRoot',
  'CSSStyleDeclaration', 'HTMLDivElement', 'HTMLSpanElement', 'HTMLStyleElement', 'HTMLTemplateElement',
  'HTMLBodyElement', 'HTMLHeadElement', 'HTMLHtmlElement', 'HTMLAnchorElement', 'HTMLImageElement',
  'HTMLFormElement', 'HTMLScriptElement', 'HTMLUnknownElement', 'Image', 'XMLDocument', 'customElements',
];
for (const name of DOM_NAMES) {
  if (!(name in g)) {
    try {
      const value = window[name];
      if (value !== undefined) {
        g[name] = value;
      }
    } catch (e) {
      // 提供されていない API は無視する
    }
  }
}

g.navigator = g.navigator || { userAgent: 'md2doc4j', language: 'en', platform: 'java' };
g.location = g.location || { href: 'about:blank', protocol: 'about:', host: '', hostname: '', origin: 'null', search: '', hash: '' };
g.devicePixelRatio = 1;
g.innerWidth = 1024;
g.innerHeight = 768;
g.screen = g.screen || { width: 1920, height: 1080, availWidth: 1920, availHeight: 1080, colorDepth: 24, pixelDepth: 24 };
g.addEventListener = g.addEventListener || (() => {});
g.removeEventListener = g.removeEventListener || (() => {});
g.matchMedia = g.matchMedia || (() => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} }));
g.getComputedStyle = g.getComputedStyle || ((el) => {
  const style = el && el.style ? el.style : {};
  return new Proxy(style, {
    get(target, prop) {
      if (prop === 'getPropertyValue') {
        return (p) => (target.getPropertyValue ? target.getPropertyValue(p) : '') || '';
      }
      const v = target[prop];
      return v === undefined ? '' : v;
    },
  });
});

installTimers(g);
installGeometry(g);
installCss(g);
