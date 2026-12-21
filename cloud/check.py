"""Disposable localhost Firestore only. No Firebase credentials or live host."""
from concurrent.futures import ThreadPoolExecutor
import base64, http.client, json, time, uuid, threading
PROJECT = 'demo-spenddiary'
ROOT = f'projects/{PROJECT}/databases/(default)/documents'
def encode(v):
    return base64.urlsafe_b64encode(json.dumps(v).encode()).decode().rstrip('=')
def request(uid, path, status=200, body=None, method=None, old=False):
    headers = {"Content-Type":"application/json"}
    if uid:
        now = int(time.time())
        claims = dict(sub=uid,user_id=uid,iat=now,auth_time=now-(900 if old else 0),
                      exp=now+3600,aud=PROJECT,iss='https://securetoken.google.com/'+PROJECT,
                      firebase=dict(sign_in_provider='google.com'))
        headers['Authorization']='Bearer '+encode({'alg':'none'})+'.'+encode(claims)+'.'
    client=http.client.HTTPConnection('127.0.0.1',8080,timeout=120)
    client.request(method or ('POST' if body else 'GET'),'/v1/'+ROOT+path,
                   json.dumps(body) if body else None,headers)
    response=client.getresponse()
    data=response.read()
    client.close()
    assert response.status==status,(path,response.status,status,data[:300])
    return json.loads(data)
def value(x):
    return { {str:'stringValue',int:'integerValue',bool:'booleanValue'}[type(x)] : x }
def write(uid,key,rev=1,deleted=False,**change):
    record=dict(id=key,op=str(uuid.uuid4()),rev=rev,deleted=deleted)
    if not deleted:
        record.update(category='Food',type='Lunch',payment='Saving',date='2026-12-21',
                      paise=25050,note='ভাত',created=1,updated=rev)
    record.update(change)
    return dict(update=dict(name=ROOT+f'/users/{uid}/expenses/e_{key}',
                            fields={k:value(v) for k,v in record.items()}),
                updateTransforms=[dict(fieldPath='changed',setToServerValue='REQUEST_TIME')])
def send(uid,w,status=200):
    return request(uid,':commit',status,dict(writes=[w] if isinstance(w,dict) else w))
def rules():
    path='/users/A/expenses'
    one=path+'/e_first'
    send('A',write('A','first'))
    request('A',one)
    request('A',path)
    for actor in [None,'B']:
        request(actor,one,403)
        request(actor,path,403)
        send(actor,write('A','first',2),403)
        send(actor,write('A','new'),403)
    for bad in [dict(paise=0),dict(paise=100000000000),dict(owner='B'),dict(category='X'),
                dict(id='wrong'),dict(note='x'*501),dict(paise='1'),dict(date='2026-13-32'),dict(date='2100-02-29'),dict(date='2026-04-31')]:
        send('A',write('A','bad',**bad),403)
    send('leap',write('leap','valid',date='2024-02-29'))
    # A rejected mixed batch must not leave its valid first operation behind.
    send('A',[write('A','atomic'),write('B','other')],403)
    request('A',path+'/e_atomic',404)
    send('A',write('A','first',3),403)
    send('A',write('A','first',2))
    send('A',write('A','first',2),403)
    request('A',one,403,method='DELETE')
    send('A',write('A','first',3,True))
    send('A',write('A','first',4),403)
    flag={'fields':{'closed':value(True)}}
    request('A','/closed/A',403,flag,'PATCH',old=True)
    request('B','/closed/A',403,flag,'PATCH')
    request('A','/closed/A',200,flag,'PATCH')
    request('A','/closed/A',403,method='DELETE')
    request('A',one,403,method='DELETE',old=True)
    request('A',one,method='DELETE')
    send('A',write('A','first'),403)
    request('A',path,403,old=True)
    print('PASS ownership, validation, revision, deletion, recent authentication and stale account',flush=True)
def load():
    gate=threading.Barrier(100)
    def user(i):
        uid='member'+str(i)
        gate.wait(timeout=60)
        send(uid,[write(uid,str(n),paise=i+1) for n in range(5)])
        docs=request(uid,'/users/'+uid+'/expenses')['documents']
        assert len(docs)==5 and all(int(d['fields']['paise']['integerValue'])==i+1 for d in docs)
    start=time.monotonic()
    with ThreadPoolExecutor(100) as pool:list(pool.map(user,range(100)))
    print('PASS 100 concurrent simulated identities, 500 writes and 500 listed records, seconds',round(time.monotonic()-start,2),flush=True)
def restore():
    for i in range(0,10000,100):
        send('large',[write('large',str(j),paise=j+1) for j in range(i,i+100)])
    start=time.monotonic()
    query={'from':[{'collectionId':'expenses'}],'orderBy':[
        {'field':{'fieldPath':x},'direction':'ASCENDING'} for x in ['changed','__name__']],'limit':128}
    seen={}
    while True:
        page=request('large','/users/large:runQuery',body={'structuredQuery':query})
        docs=[d['document'] for d in page if 'document' in d]
        for doc in docs:
            assert doc['name'] not in seen
            fields=doc['fields']
            key=fields['id']['stringValue']
            assert doc['name']==ROOT+'/users/large/expenses/e_'+key
            expected=write('large',key,paise=int(key)+1)['update']['fields']
            for field,encoded in expected.items():
                if field=='op':
                    assert str(uuid.UUID(fields[field]['stringValue']))==fields[field]['stringValue']
                else:
                    kind,content=next(iter(encoded.items()))
                    assert fields[field][kind]==(str(content) if kind=='integerValue' else content)
            seen[doc['name']]=int(fields['paise']['integerValue'])
        if len(docs)<128:break
        last=docs[-1]
        query['startAt']={'before':False,'values':[last['fields']['changed'],{'referenceValue':last['name']}]}
    assert len(seen)==10000 and sum(seen.values())==50005000
    print('PASS 10000 rows, no skipped ties or repeats, 50005000 paise, read seconds',round(time.monotonic()-start,2))
if __name__=='__main__':
    rules()
    load()
    restore()
