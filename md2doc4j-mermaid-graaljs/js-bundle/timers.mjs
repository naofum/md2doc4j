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
// setTimeout 等の代替。Java 側から __md2doc4jRunTimers() を呼び出して実行する。
export function installTimers(g) {
  let nextId = 1;
  const queue = new Map();

  g.setTimeout = (fn, delay, ...args) => {
    const id = nextId++;
    queue.set(id, { fn, args, due: Number(delay) || 0, seq: id });
    return id;
  };
  g.clearTimeout = (id) => {
    queue.delete(id);
  };
  g.setInterval = (fn, delay, ...args) => g.setTimeout(fn, delay, ...args);
  g.clearInterval = g.clearTimeout;
  g.requestAnimationFrame = (fn) => g.setTimeout(() => fn(Date.now()), 16);
  g.cancelAnimationFrame = g.clearTimeout;
  g.queueMicrotask = g.queueMicrotask || ((fn) => Promise.resolve().then(fn));

  /** 期限の早い順にタイマーを1つ実行する。実行したら true を返す。 */
  g.__md2doc4jRunTimers = () => {
    if (queue.size === 0) {
      return false;
    }
    let first = null;
    for (const [id, t] of queue) {
      if (first === null || t.due < first[1].due || (t.due === first[1].due && t.seq < first[1].seq)) {
        first = [id, t];
      }
    }
    queue.delete(first[0]);
    first[1].fn(...first[1].args);
    return true;
  };
}
