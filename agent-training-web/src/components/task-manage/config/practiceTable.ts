/** 从电子表格复制的无表头数据。只处理分隔和转义，输入、答案的内容由判题配置校验。 */
export function parsePracticeTable(text: string, maxRows: number, maxColumns: number): string[][] {
  const source = text.replace(/\r\n?/g, '\n')
  let end = source.length
  while (end && source[end - 1] === '\n') end--

  const rows: string[][] = []
  const quoted = /"((?:[^"]|"")*)"(?=\t|\n|$)/y
  let cursor = 0
  while (cursor < end) {
    if (rows.length >= maxRows) throw new Error(`本次最多可粘贴 ${maxRows} 行`)
    const row: string[] = []
    rows.push(row)
    do {
      if (row.length >= maxColumns) throw new Error(`第 ${rows.length} 行超出限制，最多 ${maxColumns} 列`)
      if (source[cursor] === '"') {
        quoted.lastIndex = cursor
        const match = quoted.exec(source)
        if (!match) throw new Error(`第 ${rows.length} 行第 ${row.length + 1} 列的双引号未配对或格式有误`)
        // Excel 会包裹带换行、制表符或引号的内容。普通的 "原文" 可能就是待匹配的答案。
        const inner = match[1]
        row.push(!inner || /[\n\t"]/.test(inner) ? inner.replace(/""/g, '"') : match[0])
        cursor = quoted.lastIndex
      } else {
        const start = cursor
        while (cursor < end && source[cursor] !== '\t' && source[cursor] !== '\n') cursor++
        row.push(source.slice(start, cursor))
      }
      // 末列为空时仍须保留，不能将空答案错当成只粘贴了输入。
    } while (source[cursor++] === '\t')
  }
  return rows
}
