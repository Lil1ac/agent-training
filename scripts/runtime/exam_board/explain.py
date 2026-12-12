"""在单个已测考场解释真实 SQL 的访问路径，保留计划和实际扫描行数。"""
import argparse
import json
from environment import connect, workdir


def nodes(plan):
    yield plan
    for child in plan.get("Plans", []):
        yield from nodes(child)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--sizes", nargs="+", type=int, default=[300, 3000, 10000])
    args = parser.parse_args()
    out = []
    with connect() as db:
        for size in args.sizes:
            exam = db.execute(
                """
                SELECT e.id FROM lab_exam e JOIN
                    (SELECT exam_id FROM lab_exam_candidate GROUP BY exam_id HAVING count(*)=%s) c
                    ON c.exam_id=e.id WHERE e.title IN ('合成考试','公开测试压测') ORDER BY e.starts_at DESC LIMIT 1
                """,
                (size,),
            ).fetchone()[0]
            seat = db.execute(
                """SELECT seat FROM lab_exam_candidate WHERE exam_id=%s AND graded>0
                                ORDER BY score DESC,seat DESC OFFSET %s LIMIT 1""",
                (exam, size // 2),
            ).fetchone()[0]
            statements = {
                "top50": (
                    """SELECT seat,points,done,rank() OVER(ORDER BY points DESC) FROM
                         (SELECT seat,score AS points,graded AS done FROM lab_exam_candidate WHERE exam_id=%s
                         AND graded>0 ORDER BY score DESC,seat DESC LIMIT 50) t ORDER BY points DESC,seat DESC""",
                    (exam,),
                ),
                "mine": (
                    """SELECT c.seat,c.score,c.graded,1+(SELECT count(*) FROM lab_exam_candidate x
                         WHERE x.exam_id=c.exam_id AND x.graded>0 AND x.score>c.score)
                         FROM lab_exam_candidate c WHERE c.exam_id=%s AND c.seat=%s AND c.graded>0""",
                    (exam, seat),
                ),
            }
            for query, (sql, params) in statements.items():
                plan = db.execute("EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) " + sql, params).fetchone()[0][0]
                scans = [
                    {
                        "method": p["Node Type"],
                        "index": p.get("Index Name"),
                        "rows": p["Actual Rows"],
                        "heap_fetches": p.get("Heap Fetches"),
                    }
                    for p in nodes(plan["Plan"])
                    if "Scan" in p["Node Type"]
                ]
                out.append(dict(size=size, query=query, execution_ms=plan["Execution Time"], scans=scans))
    (workdir() / "exam-explain.json").write_text(json.dumps(out, indent=2))
    for item in out:
        print(item)


if __name__ == "__main__":
    main()
