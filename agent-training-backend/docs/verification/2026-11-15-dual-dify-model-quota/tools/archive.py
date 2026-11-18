"""Cross-check results and archive the scoped, redacted quota experiment."""
from collections import Counter
from hashlib import sha256
import json
from math import ceil
from pathlib import Path
import re

from stack import HERE, ROOT, STATE

OUT=ROOT/'agent-training-backend/docs/verification/2026-11-15-dual-dify-model-quota'
PHASES=('warm','ungated','guarded','request-cap','token-cap')
PATTERNS=(r'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+',r'\bsk-[A-Za-z0-9_-]{20,}',r'llm-[A-Za-z0-9]{10,}')


def load(path):
    return json.loads(path.read_bytes())


def put(path,value):
    path.write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


def check(label):
    p=HERE/'measurements'/label
    ledger=load(p/'provider-after-replay.json')
    before=load(p/'provider-before-replay.json')
    rows=load(p/'postgres-runs.json')
    replies=load(p/'results.json')
    native=load(p/'dify-runs.json')
    heads=[reply['run_ids'] for reply in replies]
    assert all(len(ids)==1 for ids in heads)
    assert len(rows)==len(heads)==len({ids[0] for ids in heads})
    assert len(rows)==len(native['A'])+len(native['B'])
    assert native['A'] and native['B'] and all(row['audit_delivered_at'] for row in rows)
    ids={r['probe_id']:r['run_ids'][0] for r in replies}
    events=ledger['events']
    calls=[ev for ev in events if ev['event']=='model_attempt']
    assert Counter(ev['probe_id'] for ev in calls)=={k:1 for k in ids}
    assert all(ids[ev['probe_id']]==ev['run_id'] for ev in calls)
    assert ledger['duplicate_model_probes']=={} and ledger['inflight']==0 and ledger['pending']=={}
    forwards=[ev for ev in events if ev['event']=='proxy_forward']
    assert {ev['probe_id'] for ev in forwards}==set(ids)
    assert {ev['probe_id']:ev['engine'] for ev in forwards}=={r['probe_id']:k for k,values in native.items() for r in values}
    assert before['events']==events  # 同一 requestId 的客户端回放应跳过 Dify 和模型。
    rejected=[ev for ev in events if ev['event']=='pre_admission_reject']
    started={ev['probe_id']:ev for ev in calls}
    busy_ids={ev['run_id'] for ev in rejected}
    queue_seen=set()
    for line in (p/'queue-timeline.jsonl').read_text(encoding='utf-8').splitlines():
        snapshot=json.loads(line)
        queue_seen.update(r['id'] for r in snapshot['rows'] if r['id'] in busy_ids
                          and r['status']=='QUEUED' and r['attempts']>0)
    counts=Counter(row['status'] for row in rows)
    if label=='ungated':
        assert counts=={'SUCCEEDED':2,'FAILED':4}
        assert ledger['event_counts']['model_reject_429']==4 and max(ledger['model_attempts_by_window'].values())>ledger['max_requests']
    elif label!='warm':
        assert counts=={'SUCCEEDED':len(heads)} and rejected and queue_seen
        assert 'model_reject_429' not in ledger['event_counts']
        assert all(started[ev['probe_id']]['seq']>ev['seq'] for ev in rejected)
        assert max(ledger['model_attempts_by_window'].values())<=ledger['max_requests']
        assert max(ledger['model_accept_by_window'].values())*ledger['tokens_per_call']<=ledger['max_tokens']
        assert sum(row['dispatch_attempts'] for row in rows)==ledger['event_counts']['proxy_attempt']
    replay_files=list(p.glob(f'{label}-[0-9][0-9]-replay.json'))
    assert len(replay_files)==int(label in ('guarded','ungated'))
    for replay in replay_files:
        info=load(replay)
        assert info['run_ids']==[ids[info['probe_id']]]
    waits=sorted(r['wait_ms'] for r in rows)
    assert len(waits)==len(rows)
    return {'runs':len(rows),'statuses':dict(counts),'engine_runs':{k:len(v) for k,v in native.items()},
        'provider_attempts':ledger['event_counts']['model_attempt'],'provider_429':ledger['event_counts'].get('model_reject_429',0),
        'provider_attempts_by_window':ledger['model_attempts_by_window'],'window_seconds':ledger['window_seconds'],
        'window_request_limit':ledger['max_requests'],'window_token_limit':ledger['max_tokens'],
        'tokens_per_call':ledger['tokens_per_call'],'pre_admission_retry_events':len(rejected),
        'run_ids_with_retry':len(busy_ids),'run_ids_seen_requeued':len(queue_seen),'duplicate_model_probes':0,
        'same_request_replays':len(replay_files),'replay_new_model_calls':0,
        'wait_p95_ms':waits[ceil(.95*len(waits))-1],'wait_max_ms':waits[-1]}


def main():
    state=load(STATE)
    results={phase:check(phase) for phase in PHASES}
    secrets=[state[k] for k in ('db_password','lab_password','runtime_token','jwt_secret','inner_token','dify_key')]
    def copy(source,dest):
        raw=source.read_text(encoding='utf-8',errors='replace')
        for s in secrets: raw=raw.replace(s,'[redacted]')
        for r in PATTERNS: raw=re.sub(r,'[redacted]',raw)
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_text(raw,encoding='utf-8',newline='\n')
    OUT.mkdir(parents=True,exist_ok=True)
    for sub in ('measurements','fixture-logs','stub-logs','container-logs','container-logs-setup1'):
        for path in (HERE/sub).rglob('*'):
            if path.is_file():
                dest=OUT/path.relative_to(HERE)
                if dest.name.endswith('.private.txt'):
                    dest=dest.with_name(dest.name.replace('.private.txt','.txt'))
                copy(path,dest)
    for file in ('actual-quota.json','actual-usage.json'):
        copy(HERE/file,OUT/file)
    for file in ('stack.py','experiment.py','quota_fixture.py','lab_probe.py','archive.py'):
        copy(HERE/file,OUT/'tools'/file)
    put(OUT/'checks.json',results)
    put(OUT/'environment.json',{'dify_image':state['dify_image'],'postgres_image':state['postgres_image'],
        'lab_jar_sha256':state['lab_jar_sha256'],'lab_jar_path':state['lab_jar_path'],
        'isolated_docker_network':True,'engine_instances':2,'engine_slots_per_instance':3,
        'isolated_dify_databases':['dify_a','dify_b'],'lab_budget':{'max_active':6,'max_waiting':12,'max_wait_seconds':20},
        'model_route':'Dify native HTTP node to v1/chat/completions on isolated mock',
        'shared_quota_scope':'test reverse proxy before submitting a graph to either Dify',
        'task_and_execution_dependencies':'test metadata and audit receipt stubs',
        'setup_retry':'Initial internal-network port publishing attempt stopped before any workload. Second attempt ran solely from inside the network.'})
    manifest={}
    for file in sorted(OUT.rglob('*')):
        if not file.is_file() or file.name=='manifest.json': continue
        data=file.read_bytes()
        if any(v.encode() in data for v in secrets): raise AssertionError(f'Secret found in {file.name}')
        manifest[file.relative_to(OUT).as_posix()]={'bytes':len(data),'sha256':sha256(data).hexdigest()}
    put(OUT/'manifest.json',manifest)
    print(json.dumps({'verification':results,'files':len(manifest)},ensure_ascii=False),flush=True)


if __name__=='__main__':
    main()
