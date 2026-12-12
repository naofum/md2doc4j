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
// SVG のレイアウト計算（getBBox / getComputedTextLength / getTotalLength など）の代替。
// 文字幅は Java 側の __md2doc4jMeasureText(text, family, sizePx, weight, style) で計測する。
import { flattenPath, pointAtLength, totalLength } from './path.mjs';
import { ruleValue } from './cascade.mjs';

const DEFAULT_FONT_SIZE = 16;

export function installGeometry(g) {
  const svgProto = g.SVGElement && g.SVGElement.prototype;
  const elementProto = g.Element.prototype;

  const targets = [elementProto];
  if (svgProto && svgProto !== elementProto) {
    targets.push(svgProto);
  }
  for (const proto of targets) {
    define(proto, 'getBBox', function () {
      return toRect(bboxOf(this, g));
    });
    define(proto, 'getComputedTextLength', function () {
      return measure(g, this.textContent || '', fontOf(this)).width;
    });
    define(proto, 'getBoundingClientRect', function () {
      const r = toRect(bboxOf(this, g));
      return { ...r, top: r.y, left: r.x, right: r.x + r.width, bottom: r.y + r.height, toJSON() { return r; } };
    });
    define(proto, 'getTotalLength', function () {
      return totalLength(shapePoints(this));
    });
    define(proto, 'getPointAtLength', function (distance) {
      return pointAtLength(shapePoints(this), distance);
    });
    define(proto, 'getScreenCTM', function () {
      return { a: 1, b: 0, c: 0, d: 1, e: 0, f: 0, inverse() { return this; } };
    });
  }
  if (!g.SVGElement) {
    g.SVGElement = g.Element;
  }
}

function define(proto, name, fn) {
  Object.defineProperty(proto, name, { value: fn, configurable: true, writable: true });
}

function toRect(b) {
  if (!b) {
    return { x: 0, y: 0, width: 0, height: 0 };
  }
  return { x: b.x1, y: b.y1, width: Math.max(0, b.x2 - b.x1), height: Math.max(0, b.y2 - b.y1) };
}

function union(a, b) {
  if (!a) return b;
  if (!b) return a;
  return { x1: Math.min(a.x1, b.x1), y1: Math.min(a.y1, b.y1), x2: Math.max(a.x2, b.x2), y2: Math.max(a.y2, b.y2) };
}

function num(el, name, def = 0) {
  const v = el.getAttribute && el.getAttribute(name);
  if (v === null || v === undefined || v === '') return def;
  const n = parseFloat(v);
  return Number.isFinite(n) ? n : def;
}

function tagOf(el) {
  return (el.localName || el.tagName || '').toLowerCase();
}

function isHidden(el) {
  if (!el.getAttribute) return false;
  if (el.getAttribute('display') === 'none') return true;
  const inline = styleValue(el, 'display');
  if (inline !== null) return inline === 'none';
  return ruleValue(el, 'display') === 'none';
}

/** 図形を折れ線（部分パスの配列）として表す。長さの計算に使う。 */
function shapePoints(el) {
  switch (tagOf(el)) {
    case 'path':
      return flattenPath(el.getAttribute('d') || '');
    case 'line':
      return [[[num(el, 'x1'), num(el, 'y1')], [num(el, 'x2'), num(el, 'y2')]]];
    case 'polyline':
      return [parsePoints(el.getAttribute('points') || '')];
    case 'polygon': {
      const pts = parsePoints(el.getAttribute('points') || '');
      return pts.length > 0 ? [[...pts, pts[0]]] : [];
    }
    case 'rect': {
      const x = num(el, 'x');
      const y = num(el, 'y');
      const w = num(el, 'width');
      const h = num(el, 'height');
      return [[[x, y], [x + w, y], [x + w, y + h], [x, y + h], [x, y]]];
    }
    case 'circle':
    case 'ellipse': {
      const cx = num(el, 'cx');
      const cy = num(el, 'cy');
      const rx = tagOf(el) === 'circle' ? num(el, 'r') : num(el, 'rx');
      const ry = tagOf(el) === 'circle' ? num(el, 'r') : num(el, 'ry');
      const pts = [];
      for (let k = 0; k <= 64; k++) {
        const t = (k / 64) * 2 * Math.PI;
        pts.push([cx + rx * Math.cos(t), cy + ry * Math.sin(t)]);
      }
      return [pts];
    }
    default:
      return [];
  }
}

/** 要素のローカル座標系でのバウンディングボックス（子要素の transform は適用する）。 */
function bboxOf(el, g) {
  if (!el || isHidden(el)) return null;
  switch (tagOf(el)) {
    case 'rect':
    case 'image':
    case 'foreignobject':
    case 'use': {
      const x = num(el, 'x');
      const y = num(el, 'y');
      return { x1: x, y1: y, x2: x + num(el, 'width'), y2: y + num(el, 'height') };
    }
    case 'circle':
    case 'ellipse':
    case 'line':
    case 'polygon':
    case 'polyline':
    case 'path': {
      let box = null;
      for (const points of shapePoints(el)) {
        box = union(box, pointsBox(points));
      }
      return box;
    }
    case 'text':
      return textBox(el, g);
    case 'tspan': {
      const font = fontOf(el);
      const m = measure(g, el.textContent || '', font);
      const x = num(el, 'x', 0);
      const y = num(el, 'y', 0);
      return { x1: x, y1: y - m.ascent, x2: x + m.width, y2: y + m.descent };
    }
    case 'style':
    case 'defs':
    case 'marker':
    case 'title':
    case 'desc':
    case 'clippath':
    case 'mask':
    case 'filter':
    case 'lineargradient':
    case 'radialgradient':
    case 'pattern':
    case 'symbol':
      return null;
    default: {
      // g, svg, a, div, span など: 子要素の和集合
      let box = null;
      for (const child of el.childNodes || []) {
        if (child.nodeType === 1) {
          box = union(box, transformed(child, bboxOf(child, g)));
        } else if (child.nodeType === 3 && child.textContent.trim() !== '') {
          const m = measure(g, child.textContent, fontOf(el));
          box = union(box, { x1: 0, y1: 0, x2: m.width, y2: m.ascent + m.descent });
        }
      }
      return box;
    }
  }
}

function transformed(el, box) {
  if (!box || !el.getAttribute) return box;
  const t = el.getAttribute('transform');
  if (!t) return box;
  const m = parseTransform(t);
  const corners = [[box.x1, box.y1], [box.x2, box.y1], [box.x1, box.y2], [box.x2, box.y2]]
    .map(([x, y]) => [m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]]);
  return pointsBox(corners);
}

function multiply(a, b) {
  return [
    a[0] * b[0] + a[2] * b[1], a[1] * b[0] + a[3] * b[1],
    a[0] * b[2] + a[2] * b[3], a[1] * b[2] + a[3] * b[3],
    a[0] * b[4] + a[2] * b[5] + a[4], a[1] * b[4] + a[3] * b[5] + a[5],
  ];
}

function parseTransform(t) {
  let m = [1, 0, 0, 1, 0, 0];
  const re = /(matrix|translate|scale|rotate|skewX|skewY)\s*\(([^)]*)\)/g;
  let match;
  while ((match = re.exec(t)) !== null) {
    const a = match[2].split(/[\s,]+/).filter((s) => s !== '').map(Number);
    let n;
    switch (match[1]) {
      case 'matrix': n = a.length === 6 ? a : [1, 0, 0, 1, 0, 0]; break;
      case 'translate': n = [1, 0, 0, 1, a[0] || 0, a[1] || 0]; break;
      case 'scale': n = [a[0] ?? 1, 0, 0, a[1] ?? a[0] ?? 1, 0, 0]; break;
      case 'rotate': {
        const r = ((a[0] || 0) * Math.PI) / 180;
        const cx = a[1] || 0;
        const cy = a[2] || 0;
        n = multiply(multiply([1, 0, 0, 1, cx, cy], [Math.cos(r), Math.sin(r), -Math.sin(r), Math.cos(r), 0, 0]), [1, 0, 0, 1, -cx, -cy]);
        break;
      }
      case 'skewX': n = [1, 0, Math.tan(((a[0] || 0) * Math.PI) / 180), 1, 0, 0]; break;
      case 'skewY': n = [1, Math.tan(((a[0] || 0) * Math.PI) / 180), 0, 1, 0, 0]; break;
      default: n = [1, 0, 0, 1, 0, 0];
    }
    m = multiply(m, n);
  }
  return m;
}

function pointsBox(points) {
  let box = null;
  for (const [x, y] of points) {
    if (!Number.isFinite(x) || !Number.isFinite(y)) continue;
    box = union(box, { x1: x, y1: y, x2: x, y2: y });
  }
  return box;
}

function parsePoints(s) {
  const n = s.trim().split(/[\s,]+/).filter((v) => v !== '').map(Number);
  const pts = [];
  for (let i = 0; i + 1 < n.length; i += 2) pts.push([n[i], n[i + 1]]);
  return pts;
}

function styleValue(el, prop) {
  const style = el.getAttribute && el.getAttribute('style');
  if (!style) return null;
  const m = new RegExp('(?:^|;)\\s*' + prop + '\\s*:\\s*([^;!]+)').exec(style);
  return m ? m[1].trim() : null;
}

/** 継承される表示プロパティの値（style 属性 > 表示属性 > CSS ルール > 親要素）。 */
function inherited(el, prop) {
  for (let e = el; e && e.getAttribute; e = e.parentNode) {
    const v = styleValue(e, prop) || e.getAttribute(prop) || ruleValue(e, prop);
    if (v && v !== 'inherit') return v;
  }
  return null;
}

function fontOf(el) {
  const defaults = globalThis.__md2doc4jDefaultFont || {};
  const baseSize = defaults.size || DEFAULT_FONT_SIZE;
  return {
    family: inherited(el, 'font-family') || defaults.family || 'sans-serif',
    size: parseSize(inherited(el, 'font-size'), baseSize),
    weight: inherited(el, 'font-weight') || 'normal',
    style: inherited(el, 'font-style') || 'normal',
  };
}

function parseSize(v, def) {
  if (v === null || v === undefined || v === '') return def;
  const n = parseFloat(v);
  if (!Number.isFinite(n)) return def;
  if (/em$/.test(v)) return n * def;
  if (/pt$/.test(v)) return (n * 4) / 3;
  return n;
}

function measure(g, text, font) {
  if (typeof g.__md2doc4jMeasureText === 'function') {
    const r = g.__md2doc4jMeasureText(text, font.family, font.size, String(font.weight), String(font.style));
    return { width: r[0], ascent: r[1], descent: r[2] };
  }
  return { width: text.length * font.size * 0.6, ascent: font.size * 0.8, descent: font.size * 0.2 };
}

function lengthAttr(el, name, fontSize) {
  const v = el.getAttribute(name);
  if (v === null || v === undefined || v === '') return null;
  const n = parseFloat(v);
  if (!Number.isFinite(n)) return null;
  return /em$/.test(v) ? n * fontSize : n;
}

/** text 要素: y / dy を持つ tspan を行として扱う。 */
function textBox(el, g) {
  const font = fontOf(el);
  const anchor = inherited(el, 'text-anchor') || 'start';
  const baseX = num(el, 'x', 0);
  let curY = num(el, 'y', 0) + (lengthAttr(el, 'dy', font.size) || 0);

  const lines = [];
  let inline = '';
  for (const child of el.childNodes || []) {
    if (child.nodeType === 1 && tagOf(child) === 'tspan'
      && (child.getAttribute('y') !== null || child.getAttribute('dy') !== null || child.getAttribute('x') !== null)) {
      if (inline.trim() !== '') {
        lines.push({ x: baseX, y: curY, text: inline, font });
        inline = '';
      }
      const f = fontOf(child);
      const y = lengthAttr(child, 'y', f.size);
      const dy = lengthAttr(child, 'dy', f.size) || 0;
      curY = (y !== null ? y : curY) + dy;
      const x = lengthAttr(child, 'x', f.size);
      lines.push({ x: x !== null ? x : baseX, y: curY, text: child.textContent || '', font: f });
    } else if (child.nodeType === 1 || child.nodeType === 3) {
      inline += child.textContent || '';
    }
  }
  if (inline.trim() !== '' || lines.length === 0) {
    lines.push({ x: baseX, y: curY, text: inline, font });
  }

  let box = null;
  for (const line of lines) {
    const m = measure(g, line.text, line.font);
    let x1 = line.x;
    if (anchor === 'middle') x1 -= m.width / 2;
    else if (anchor === 'end') x1 -= m.width;
    box = union(box, { x1, y1: line.y - m.ascent, x2: x1 + m.width, y2: line.y + m.descent });
  }
  return box;
}
