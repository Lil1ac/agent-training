import http from 'k6/http'
import exec from 'k6/execution'
import { SharedArray } from 'k6/data'
import { Counter, Trend } from 'k6/metrics'

const roster = new SharedArray('roster', () => JSON.parse(open(__ENV.ROSTER)))
const exams = __ENV.EXAMS.split(',')
const rate = Number(__ENV.RATE),
  duration = Number(__ENV.SECONDS),
  warm = Number(__ENV.WARM)
const timing = new Trend('board_ms', true),
  reads = new Counter('board_reads'),
  bad = new Counter('board_bad')
function arrival(seconds, startTime) {
  return {
    executor: 'constant-arrival-rate',
    rate,
    timeUnit: '1s',
    duration: seconds + 's',
    startTime,
    preAllocatedVUs: Math.max(8, Math.min(120, Math.ceil(rate / 5))),
    maxVUs: Math.max(25, Math.ceil(rate / 2)),
    gracefulStop: '4s'
  }
}
export const options = {
  scenarios: { warm: arrival(warm, '0s'), measure: arrival(duration, warm + 1 + 's') },
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
  thresholds: { 'dropped_iterations{scenario:measure}': ['count>=0'] }
}
export default function () {
  const n = exec.scenario.iterationInTest
  const seat =
    (Math.floor(n / exams.length) * 137 + Math.floor(n / (roster.length * exams.length))) %
    roster.length
  const res = http.get(__ENV.BASE + '/api/lab/' + (__ENV.BOARD_ROUTE || 'tests') + '/' + exams[n % exams.length] + '/board', {
    headers: { Authorization: roster[seat] },
    tags: { name: 'exam_board' },
    timeout: '4s'
  })
  if (exec.scenario.name !== 'measure') return
  let ok = false
  try {
    const body = res.json(),
      b = body.data
    ok =
      res.status === 200 &&
      body.code === 200 &&
      Array.isArray(b.top) &&
      b.top.length === Math.min(50, Number(__ENV.GRADED)) &&
      !b.frozen &&
      !b.finalized &&
      (b.mine == null || b.mine.seat === seat + 1)
  } catch {
    /* 无有效响应同样纳入错误率。 */
  }
  timing.add(res.timings.duration)
  reads.add(1)
  bad.add(ok ? 0 : 1)
}
export function handleSummary(data) {
  const m = data.metrics,
    result = {
      times: m.board_ms?.values,
      reads: m.board_reads?.values.count || 0,
      bad: m.board_bad?.values.count || 0,
      dropped: m['dropped_iterations{scenario:measure}']?.values.count || 0
    }
  return { [__ENV.RESULT]: JSON.stringify(result) }
}
