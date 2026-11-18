"""Run the synthetic quota contrast through the actual Lab queue and both Dify APIs."""
from collections import Counter
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
from threading import Event, Thread
import time

from stack import HERE, STATE, docker, name, pg

BASE = HERE/'measurements'
PY = '/app/api/.venv/bin/python'
MODEL = 'http://fixture:47192/v1/chat/completions'


def iso():
    return datetime.now(timezone.utc).isoformat()


def save(path, value):
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False)+'\n', encoding='utf-8')


def fixture(state, suffix, data=None):
    code = """import json,sys,urllib.request
raw=json.dumps(json.loads(sys.argv[2])).encode() if len(sys.argv)>2 else None
rq=urllib.request.Request('http://127.0.0.1:47192'+sys.argv[1],data=raw,headers={'Content-Type':'application/json'})
print(urllib.request.urlopen(rq,timeout=5).read().decode())
"""
    args = [suffix]+([json.dumps(data)] if data is not None else [])
    return json.loads(docker('exec',name(state,'fixture'),PY,'-c',code,*args))


def observe(state, output, done):
    query = """SELECT COALESCE(json_agg(json_build_object(
        'id',id,'status',status,'attempts',dispatch_attempts,'created_at',created_at,
        'queue_available_at',queue_available_at,'dispatched_at',dispatched_at,
        'finished_at',finished_at,'audit_delivered_at',audit_delivered_at
    ) ORDER BY run_sequence),'[]') FROM lab_workflow_run"""
    with (output/'queue-timeline.jsonl').open('w', encoding='utf-8') as logfile:
        while True:
            snapshot={'at_utc':iso(),'rows':json.loads(pg(state,'verification',query))}
            logfile.write(json.dumps(snapshot)+'\n')
            logfile.flush()
            if done.wait(.26): break


def batch(state, label, count, output, replay=None):
    args=['docker','exec',name(state,'fixture'),PY,'/probe/lab_probe.py','batch',
          '--lab','http://lab:8084','--task-id',state['task_id'],'--model-url',MODEL,
          '--prefix',label,'--count',str(count),'--output','/probe/measurements/'+output.name]
    if replay is not None: args+=['--replay',replay]
    log=output/('runner.txt' if replay is None else 'replay-runner.txt')
    with log.open('wb') as handle:
        result=subprocess.run(args,stdout=handle,stderr=subprocess.STDOUT,timeout=70)
    if result.returncode:
        raise RuntimeError(f'Batch tool failed, see {log}')


def rows_for(state, results):
    run_ids = {run for row in results for run in row['run_ids']}
    if not run_ids: return []
    objects=','.join("'"+value+"'" for value in sorted(run_ids))
    return json.loads(pg(state,'verification',f"""
      SELECT COALESCE(json_agg(json_build_object('id',id,'request_id',request_id,'status',status,
       'dispatch_attempts',dispatch_attempts,'audit_attempts',audit_attempts,'audit_delivered_at',audit_delivered_at,
       'created_at',created_at,'finished_at',finished_at,'dispatched_at',dispatched_at,'queue_deadline',queue_deadline,
       'wait_ms',round(extract(epoch from (dispatched_at-created_at))*1000),'terminal_event',terminal_event)
       ORDER BY run_sequence),'[]') FROM lab_workflow_run WHERE id IN ({objects})
    """))


def native_rows(state,label):
    result={}
    for engine in ('a','b'):
        result[engine.upper()]=json.loads(pg(state,'dify_'+engine,f"""
            SELECT COALESCE(json_agg(json_build_object('id',id,'app_id',app_id,
             'probe_id',inputs::jsonb->>'probe_id','status',status,'elapsed_time',elapsed_time,
             'created_at',created_at,'finished_at',finished_at) ORDER BY created_at),'[]')
            FROM workflow_runs WHERE inputs::jsonb->>'probe_id' LIKE '{label}-%';
        """))
    return result


def run_phase(state, label, config, count, replay_policy=None):
    output=BASE/label
    output.mkdir(parents=True)
    settings=fixture(state,'/control/reset',config)
    save(output/'window.json',settings)
    done=Event()
    sampler=Thread(target=observe,args=(state,output,done),daemon=True)
    sampler.start()
    try:
        batch(state,label,count,output)
        results=json.loads((output/'results.json').read_bytes())
        stats=fixture(state,'/control/stats')
        save(output/'provider-before-replay.json',stats)
        if replay_policy == 'failed':
            probe=next((item['probe_id'] for item in stats['events'] if item['event']=='model_reject_429'),None)
        elif replay_policy == 'first':
            probe=results[0]['probe_id']
        else:
            probe=None
        if probe:
            batch(state,label,count,output,replay=probe)
        deadline=time.monotonic()+8
        persisted=[]
        while time.monotonic()<deadline:
            persisted=rows_for(state,results)
            if not persisted or all(row['audit_delivered_at'] for row in persisted): break
            time.sleep(.35)
        save(output/'postgres-runs.json',persisted)
        save(output/'dify-runs.json',native_rows(state,label))
        final=fixture(state,'/control/stats')
        save(output/'provider-after-replay.json',final)
        summary={'label':label,'submitted':count,'replayed_probe':probe,
            'platform_statuses':dict(Counter(x['status'] for x in persisted)),
            'before_replay_counts':stats['event_counts'],'after_replay_counts':final['event_counts'],
            'max_model_attempts_per_window':max(final['model_attempts_by_window'].values(),default=0),
            'max_model_tokens_per_window':max(final['model_accept_by_window'].values(),default=0)*final['tokens_per_call'],
            'used_engines':sorted({ev['engine'] for ev in final['events'] if ev['event']=='model_attempt' and ev.get('engine')}),
            'duplicates':final['duplicate_model_probes'],'inflight_at_end':final['inflight']}
        save(output/'summary.json',summary)
        print(json.dumps(summary),flush=True)
        return summary
    finally:
        done.set()
        sampler.join(timeout=5)


def main():
    state=json.loads(STATE.read_bytes())
    basic={'window_seconds':3,'tokens_per_call':100,'max_requests':2,'max_tokens':200,'delay_seconds':.15}
    warm=run_phase(state,'warm',dict(basic,mode='ungated',window_seconds=10),2)
    assert warm['platform_statuses']=={'SUCCEEDED':2} and warm['used_engines']==['A','B'], 'Read the warm-up evidence'
    base=run_phase(state,'ungated',dict(basic,mode='ungated'),6,replay_policy='failed')
    guarded=run_phase(state,'guarded',dict(basic,mode='guarded'),6,replay_policy='first')
    save(BASE/'summary.json',{'finished_utc':iso(),'scenario':basic,'warm':warm,'ungated':base,'guarded':guarded})


if __name__=='__main__':
    main()
