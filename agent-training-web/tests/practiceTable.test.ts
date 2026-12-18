import { test } from 'node:test'
import assert from 'node:assert/strict'
import { parsePracticeTable } from '../src/components/task-manage/config/practiceTable.ts'

test('逐行读取无表头数据，只有输入也能导入，不裁剪内容', () => {
  assert.deepEqual(parsePracticeTable(' 第一例 \r\n第二例\r第三例\n', 3, 1), [[' 第一例 '], ['第二例'], ['第三例']])
  assert.deepEqual(parsePracticeTable('', 0, 0), [])
  assert.deepEqual(parsePracticeTable('\r\n', 0, 0), [])
  assert.deepEqual(parsePracticeTable('\t中间\t\r\n问题\t\t答案\r\n', 2, 3), [
    ['', '中间', ''],
    ['问题', '', '答案']
  ])
})

test('Excel 单元格中的换行和制表符不占用新的行列，双引号只解码一次', () => {
  const text = '"第 1 行\r\n第 2 行\t""引文"""\t"{""名字"":""小林""}"\r\n普通\t""'
  assert.deepEqual(parsePracticeTable(text, 2, 2), [
    ['第 1 行\n第 2 行\t"引文"', '{"名字":"小林"}'],
    ['普通', '']
  ])
})

test('手工粘贴的 JSON 和文本保留原样，不把引号或逗号当作额外分隔符', () => {
  const json = JSON.stringify({ 备注: '型号 12" 和 13"', 选项: ['A', 'B'] })
  assert.deepEqual(parsePracticeTable('保留 "符号"\t' + json + '\n"原文"\t[1,2]', 2, 2), [
    ['保留 "符号"', json],
    ['"原文"', '[1,2]']
  ])
})

test('拒绝超出剩余容量的数据，错误位置按逻辑行和列计算', () => {
  assert.throws(() => parsePracticeTable('甲\n乙', 1, 2), /最多.*1.*行/)
  assert.throws(() => parsePracticeTable('甲\n乙\t丙\t', 2, 2), /第 2 行.*2.*列/)
  assert.throws(() => parsePracticeTable('"甲\n乙"\n丙\t"丁', 3, 2), /第 2 行第 2 列.*引号/)
  assert.throws(() => parsePracticeTable('"甲"乙\t丙', 1, 2), /第 1 行第 1 列.*引号/)
})
