/** DOM을 만드는 작은 도우미. 값은 모두 textContent로 넣는다(서버가 준 문자열을 HTML로 해석하지 않는다). */

type Child = Node | string | number | null | undefined | false;

export function h<K extends keyof HTMLElementTagNameMap>(
  tag: K,
  attrs: Record<string, string> | null = null,
  ...children: Child[]
): HTMLElementTagNameMap[K] {
  const element = document.createElement(tag);
  if (attrs) {
    for (const [key, value] of Object.entries(attrs)) {
      element.setAttribute(key, value);
    }
  }
  for (const child of children) {
    if (child === null || child === undefined || child === false) {
      continue;
    }
    element.append(child instanceof Node ? child : String(child));
  }
  return element;
}

/** 표: 머리글과 행. 숫자 칸(numeric에 든 열 번호)은 오른쪽 정렬. */
export function table(head: string[], rows: (string | number | Node)[][], numeric: number[] = []): HTMLTableElement {
  const cls = (i: number): Record<string, string> | null => (numeric.includes(i) ? { class: 'num' } : null);
  return h('table', { class: 'rows' },
    h('thead', null, h('tr', null, ...head.map((text, i) => h('th', cls(i), text)))),
    h('tbody', null, ...rows.map((row) => h('tr', null, ...row.map((cell, i) => h('td', cls(i), cell))))),
  );
}
