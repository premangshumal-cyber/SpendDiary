"""Send public dependency coordinates only to OSV."""
import json, sys, urllib.request
items = [line.split()[1:] for line in open(sys.argv[1]) if line.startswith('MAVEN ')]
assert len(items)>50
hits = 0
for start in range(0,len(items),100):
    batch = items[start:start+100]
    payload = {'queries':[{'package':{'ecosystem':'Maven','name':name}, 'version':version}
                          for name,version in batch]}
    request = urllib.request.Request('https://api.osv.dev/v1/querybatch',json.dumps(payload).encode(),
                                     {'Content-Type':'application/json'})
    with urllib.request.urlopen(request,timeout=60) as response:
        results=json.load(response)['results']
    assert len(results)==len(batch)
    for item,result in zip(batch,results):
        for finding in result.get('vulns',[]):
            hits+=1
            print(item,finding['id'])
print('OSV Maven coordinates',len(items),'matches',hits)
assert hits==0
