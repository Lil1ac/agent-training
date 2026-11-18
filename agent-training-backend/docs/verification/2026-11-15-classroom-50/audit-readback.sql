
SELECT json_build_object(
  'control',(SELECT json_build_object('max_active',max_active,'max_waiting',max_waiting)
             FROM lab_run_queue_control WHERE id=1),
  'runs',(SELECT COALESCE(json_agg(row_to_json(r)),'[]') FROM (
       SELECT id AS run_id, request_id, user_id, task_version_id, mode,status,created_at,dispatched_at,finished_at,
              round(EXTRACT(EPOCH FROM(dispatched_at-created_at))*1000,2) AS queue_ms,
              EXTRACT(EPOCH FROM(queue_deadline-created_at)) AS queue_budget_seconds,
              dispatch_attempts, audit_delivered_at, audit_payload IS NOT NULL AS audit_pending,
              terminal_event->>'event' AS terminal_event, terminal_event->>'code' AS terminal_code
       FROM lab_workflow_run WHERE task_id='0dfaeca2-113c-49fb-a6ae-b83fb781fca9' ORDER BY created_at,id
  ) r),
  'traces',(SELECT COALESCE(json_agg(row_to_json(t)),'[]') FROM (
       SELECT id AS trace_id, user_id, task_version_id, execution_mode, status, created_at, deleted,
              outputs IS NOT NULL AS outputs_present,
              (SELECT count(*) FROM execution_snapshot s WHERE s.execution_trace_id=t.id) AS snapshots
       FROM execution_trace t WHERE task_id='0dfaeca2-113c-49fb-a6ae-b83fb781fca9' ORDER BY created_at,id
  ) t),
  'saved_students',(SELECT count(DISTINCT user_id) FROM student_workflow WHERE task_id='0dfaeca2-113c-49fb-a6ae-b83fb781fca9' AND deleted=0));