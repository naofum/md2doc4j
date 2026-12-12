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
// linkedom の HTMLCanvasElement 用（npm の canvas パッケージの代わり）。
// cytoscape（architecture 図など）は canvas に描画しようとするが、レイアウトの計算だけが必要なため、
// 描画は何もしない 2D コンテキストを返す。measureText は Java 側の文字幅計測を使う。

const FONT = /(?:^|\s)(italic|oblique)?\s*(normal|bold|bolder|lighter|[1-9]00)?\s*([\d.]+)(px|pt|em)\s*(?:\/\S+\s+)?(.+)$/i;

function parseFont(font) {
  const m = FONT.exec(String(font || '10px sans-serif'));
  if (!m) {
    return { style: 'normal', weight: 'normal', size: 10, family: 'sans-serif' };
  }
  let size = parseFloat(m[3]);
  if (m[4] === 'pt') size = (size * 4) / 3;
  if (m[4] === 'em') size *= 16;
  return { style: m[1] || 'normal', weight: m[2] || 'normal', size, family: m[5].trim() };
}

function createContext(canvas) {
  const state = {
    canvas,
    font: '10px sans-serif',
    measureText(text) {
      const f = parseFont(this.font);
      const s = String(text);
      let width = s.length * f.size * 0.6;
      let ascent = f.size * 0.8;
      let descent = f.size * 0.2;
      if (typeof globalThis.__md2doc4jMeasureText === 'function') {
        const r = globalThis.__md2doc4jMeasureText(s, f.family, f.size, String(f.weight), String(f.style));
        width = r[0];
        ascent = r[1];
        descent = r[2];
      }
      return {
        width,
        actualBoundingBoxLeft: 0,
        actualBoundingBoxRight: width,
        actualBoundingBoxAscent: ascent,
        actualBoundingBoxDescent: descent,
        fontBoundingBoxAscent: ascent,
        fontBoundingBoxDescent: descent,
      };
    },
    getImageData(x, y, w, h) {
      return { width: w, height: h, data: new Uint8ClampedArray(Math.max(0, w * h * 4)) };
    },
    createImageData(w, h) {
      return { width: w, height: h, data: new Uint8ClampedArray(Math.max(0, w * h * 4)) };
    },
    getTransform() {
      return { a: 1, b: 0, c: 0, d: 1, e: 0, f: 0 };
    },
    isPointInPath() {
      return false;
    },
    isPointInStroke() {
      return false;
    },
    getLineDash() {
      return [];
    },
  };
  const noop = () => undefined;
  const gradient = () => ({ addColorStop: noop });
  state.createLinearGradient = gradient;
  state.createRadialGradient = gradient;
  state.createConicGradient = gradient;
  state.createPattern = () => ({ setTransform: noop });
  return new Proxy(state, {
    get(target, prop) {
      if (prop in target) return target[prop];
      return typeof prop === 'string' ? noop : undefined;
    },
    set(target, prop, value) {
      target[prop] = value;
      return true;
    },
  });
}

class Canvas {
  constructor(width, height) {
    this.width = width;
    this.height = height;
    this.context = null;
  }

  getContext(type) {
    if (type !== '2d') {
      return null;
    }
    if (!this.context) {
      this.context = createContext(this);
    }
    return this.context;
  }

  toDataURL() {
    return 'data:,';
  }
}

export function createCanvas(width, height) {
  return new Canvas(width, height);
}

export default { createCanvas };
