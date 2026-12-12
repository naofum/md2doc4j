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
// shim.mjs（DOM の代替）は別のスクリプトとして先に実行される（bundle.mjs 参照）。
// ESM の分割ビルドでは import の評価順が保証されないため、ここでは import しない。
import mermaid from 'mermaid';

let counter = 0;

/**
 * Java 側から呼び出す描画関数。
 *
 * @param {string} code    Mermaid のソース
 * @param {string} options JSON 文字列（theme, fontFamily, fontSize）
 * @returns {Promise<string>} SVG
 */
globalThis.md2doc4jRender = async (code, options) => {
  const opts = options ? JSON.parse(options) : {};
  const fontFamily = opts.fontFamily || 'sans-serif';
  const fontSize = opts.fontSize || 16;
  globalThis.__md2doc4jDefaultFont = { family: fontFamily, size: fontSize };

  mermaid.initialize({
    startOnLoad: false,
    securityLevel: 'strict',
    theme: opts.theme || 'default',
    // mermaid 12 の既定は elk（elkjs, EPL-2.0）。ライセンスの都合で同梱しないため dagre（MIT）を使う
    layout: 'dagre',
    // 出力を再現可能にする（roughjs の乱数）
    handDrawnSeed: 1,
    fontFamily,
    themeVariables: { fontFamily, fontSize: fontSize + 'px' },
    // Batik は foreignObject（HTML ラベル）を描画できないため SVG の text を使う
    htmlLabels: false,
    flowchart: { htmlLabels: false, useMaxWidth: false },
    sequence: { useMaxWidth: false },
    class: { htmlLabels: false, useMaxWidth: false },
    state: { useMaxWidth: false },
    er: { useMaxWidth: false },
    gantt: { useMaxWidth: false },
    pie: { useMaxWidth: false },
    journey: { useMaxWidth: false },
    mindmap: { useMaxWidth: false },
    gitGraph: { useMaxWidth: false },
  });

  const id = 'md2doc4j-' + ++counter;
  try {
    const { svg } = await mermaid.render(id, code);
    return svg;
  } finally {
    const leftover = document.getElementById('d' + id);
    if (leftover && leftover.parentNode) {
      leftover.parentNode.removeChild(leftover);
    }
  }
};

globalThis.md2doc4jMermaidVersion = () => __MERMAID_VERSION__;
