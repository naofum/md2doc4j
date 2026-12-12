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
// SVG パスを折れ線に近似する（長さ・途中の点・外接矩形の計算用）。

const CURVE_STEPS = 16;

/**
 * パス文字列を部分パス（点の配列）の配列にする。
 * @returns {Array<Array<[number, number]>>}
 */
export function flattenPath(d) {
  const tokens = String(d).match(/[a-zA-Z]|[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?/g) || [];
  const subpaths = [];
  let current = null;
  let i = 0;
  let cmd = '';
  let x = 0;
  let y = 0;
  let sx = 0;
  let sy = 0;
  let lastCtrl = null; // 直前の C/S または Q/T の制御点（反射用）
  let lastType = '';

  const isCmd = (t) => /^[a-zA-Z]$/.test(t);
  const hasNum = () => i < tokens.length && !isCmd(tokens[i]);
  const n = () => parseFloat(tokens[i++]);
  const lineTo = (nx, ny) => {
    if (!current) {
      current = [[x, y]];
      subpaths.push(current);
    }
    current.push([nx, ny]);
    x = nx;
    y = ny;
  };

  while (i < tokens.length) {
    if (isCmd(tokens[i])) {
      cmd = tokens[i++];
    } else if (!cmd) {
      i++;
      continue;
    }
    const rel = cmd !== cmd.toUpperCase();
    const c = cmd.toUpperCase();
    if (c === 'Z') {
      if (current) {
        lineTo(sx, sy);
      }
      current = null;
      lastType = 'Z';
      continue;
    }
    if (!hasNum()) {
      continue;
    }
    const ox = rel ? x : 0;
    const oy = rel ? y : 0;
    switch (c) {
      case 'M': {
        x = ox + n();
        y = oy + n();
        sx = x;
        sy = y;
        current = [[x, y]];
        subpaths.push(current);
        cmd = rel ? 'l' : 'L';
        lastType = 'M';
        break;
      }
      case 'L':
        lineTo(ox + n(), oy + n());
        lastType = 'L';
        break;
      case 'H':
        lineTo(ox + n(), y);
        lastType = 'L';
        break;
      case 'V':
        lineTo(x, oy + n());
        lastType = 'L';
        break;
      case 'C':
      case 'S': {
        let c1;
        if (c === 'C') {
          c1 = [ox + n(), oy + n()];
        } else {
          c1 = lastType === 'C' && lastCtrl ? [2 * x - lastCtrl[0], 2 * y - lastCtrl[1]] : [x, y];
        }
        const c2 = [ox + n(), oy + n()];
        const end = [ox + n(), oy + n()];
        cubic([x, y], c1, c2, end, lineTo);
        lastCtrl = c2;
        lastType = 'C';
        break;
      }
      case 'Q':
      case 'T': {
        let c1;
        if (c === 'Q') {
          c1 = [ox + n(), oy + n()];
        } else {
          c1 = lastType === 'Q' && lastCtrl ? [2 * x - lastCtrl[0], 2 * y - lastCtrl[1]] : [x, y];
        }
        const end = [ox + n(), oy + n()];
        quadratic([x, y], c1, end, lineTo);
        lastCtrl = c1;
        lastType = 'Q';
        break;
      }
      case 'A': {
        const rx = n();
        const ry = n();
        const rot = n();
        const large = n();
        const sweep = n();
        const end = [ox + n(), oy + n()];
        arc([x, y], rx, ry, rot, large, sweep, end, lineTo);
        lastType = 'A';
        break;
      }
      default:
        i++;
    }
  }
  return subpaths;
}

function cubic(p0, p1, p2, p3, lineTo) {
  for (let k = 1; k <= CURVE_STEPS; k++) {
    const t = k / CURVE_STEPS;
    const mt = 1 - t;
    lineTo(
      mt * mt * mt * p0[0] + 3 * mt * mt * t * p1[0] + 3 * mt * t * t * p2[0] + t * t * t * p3[0],
      mt * mt * mt * p0[1] + 3 * mt * mt * t * p1[1] + 3 * mt * t * t * p2[1] + t * t * t * p3[1],
    );
  }
}

function quadratic(p0, p1, p2, lineTo) {
  for (let k = 1; k <= CURVE_STEPS; k++) {
    const t = k / CURVE_STEPS;
    const mt = 1 - t;
    lineTo(
      mt * mt * p0[0] + 2 * mt * t * p1[0] + t * t * p2[0],
      mt * mt * p0[1] + 2 * mt * t * p1[1] + t * t * p2[1],
    );
  }
}

/** SVG の楕円弧（端点パラメーター化 → 中心パラメーター化）。 */
function arc(p0, rx, ry, rotDeg, large, sweep, p1, lineTo) {
  if (rx === 0 || ry === 0 || (p0[0] === p1[0] && p0[1] === p1[1])) {
    lineTo(p1[0], p1[1]);
    return;
  }
  rx = Math.abs(rx);
  ry = Math.abs(ry);
  const phi = (rotDeg * Math.PI) / 180;
  const cos = Math.cos(phi);
  const sin = Math.sin(phi);
  const dx = (p0[0] - p1[0]) / 2;
  const dy = (p0[1] - p1[1]) / 2;
  const x1p = cos * dx + sin * dy;
  const y1p = -sin * dx + cos * dy;
  const lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
  if (lambda > 1) {
    rx *= Math.sqrt(lambda);
    ry *= Math.sqrt(lambda);
  }
  const num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
  const den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
  let coef = Math.sqrt(Math.max(0, num / den));
  if (Boolean(large) === Boolean(sweep)) coef = -coef;
  const cxp = (coef * rx * y1p) / ry;
  const cyp = (-coef * ry * x1p) / rx;
  const cx = cos * cxp - sin * cyp + (p0[0] + p1[0]) / 2;
  const cy = sin * cxp + cos * cyp + (p0[1] + p1[1]) / 2;
  const angle = (ux, uy, vx, vy) => {
    const a = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
    return a;
  };
  const theta1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
  let delta = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
  if (!sweep && delta > 0) delta -= 2 * Math.PI;
  if (sweep && delta < 0) delta += 2 * Math.PI;
  const steps = Math.max(4, Math.ceil((Math.abs(delta) / (Math.PI / 2)) * CURVE_STEPS / 2));
  for (let k = 1; k <= steps; k++) {
    const t = theta1 + (delta * k) / steps;
    const ex = rx * Math.cos(t);
    const ey = ry * Math.sin(t);
    if (k === steps) {
      lineTo(p1[0], p1[1]);
    } else {
      lineTo(cos * ex - sin * ey + cx, sin * ex + cos * ey + cy);
    }
  }
}

export function polylineLength(points) {
  let len = 0;
  for (let k = 1; k < points.length; k++) {
    len += Math.hypot(points[k][0] - points[k - 1][0], points[k][1] - points[k - 1][1]);
  }
  return len;
}

export function totalLength(subpaths) {
  return subpaths.reduce((sum, p) => sum + polylineLength(p), 0);
}

export function pointAtLength(subpaths, distance) {
  let remaining = Math.max(0, distance);
  let last = null;
  for (const points of subpaths) {
    for (let k = 1; k < points.length; k++) {
      const a = points[k - 1];
      const b = points[k];
      const seg = Math.hypot(b[0] - a[0], b[1] - a[1]);
      if (remaining <= seg) {
        const t = seg === 0 ? 0 : remaining / seg;
        return { x: a[0] + (b[0] - a[0]) * t, y: a[1] + (b[1] - a[1]) * t };
      }
      remaining -= seg;
      last = b;
    }
    if (!last && points.length > 0) last = points[0];
  }
  return last ? { x: last[0], y: last[1] } : { x: 0, y: 0 };
}
