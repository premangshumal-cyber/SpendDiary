from pathlib import Path
import csv, statistics, xml.etree.ElementTree as ET
reports = list(Path('native/build/test-results/testDebugUnitTest').glob('TEST-*.xml'))
assert reports
total = 0
for file in reports:
    suite = ET.parse(file).getroot()
    assert all(int(suite.get(k,0)) == 0 for k in ('errors','failures','skipped'))
    print(file.stem, suite.get('tests'))
    total += int(suite.get('tests'))
print('Android unit tests passed', total)
with open('native/build/evidence/room.csv') as stream:
    rows=list(csv.DictReader(stream))
for size in ['100','1000','10000','100000']:
    print('December median ms',size, {op:round(statistics.median(int(r['nanoseconds']) for r in rows
        if r['shape']=='december' and r['count']==size and r['operation']==op)/1e6,3)
        for op in ['summary','page50','commit']})
