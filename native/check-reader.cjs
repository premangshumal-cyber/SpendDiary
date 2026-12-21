// Runs the exact migration document on an isolated Chromium profile. No server.
const { chromium } = require('playwright')
const assert = require('node:assert/strict')
const path = require('node:path')
const fixture = require('./src/test/resources/summary-v1.json')
;(async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH})
  try {
    const p = await browser.newPage()
    await p.route('**/*',r=>r.fulfill({path:path.join(__dirname,'src/main/assets/legacy.html')}))
    async function read(host='localhost') {
      await p.goto('https://'+host+'/')
      await p.waitForFunction(()=>result !== null)
      return p.evaluate(()=>JSON.parse(window.diaryBatch()))
    }
    assert.equal((await read('invalid.test')).error,'origin')
    assert.equal((await read()).error,'absent')
    assert.deepEqual(await p.evaluate(()=>indexedDB.databases()),[])
    for (const version of [10,20]) {
      const source = Array.from({length:201},(_,i)=>({...fixture.entries[i%8],id:'item'+String(i).padStart(3,'0')}))
      if (version===10) {
        delete source[0].updated
        delete source[0].note
        delete source[0].type
      }
      await p.evaluate(({version,source})=>new Promise((resolve,reject)=>{
        const q=indexedDB.open('SpendDiary',version)
        q.onupgradeneeded=()=>{
          const store=version===10?q.result.createObjectStore('expenses',{keyPath:'id'}):q.transaction.objectStore('expenses')
          if (version===20) q.result.createObjectStore('settings',{keyPath:'name'}).put({name:'backupMonth',value:'2026-11'})
          for(const r of source)store.put(r)
        }
        q.onsuccess=()=>{q.result.close();resolve()}
        q.onerror=()=>reject(q.error)
      }),{version,source})
      let batch=await read()
      const records=[]
      while(true){
        assert.equal(batch.expected,201)
        assert.equal(batch.reminder,version===10?null:'2026-11')
        assert.ok(batch.rows.length<=96)
        records.push(...batch.rows)
        if(batch.done)break
        await p.evaluate(()=>window.diaryNext())
        await p.waitForFunction(()=>result !== null)
        batch=await p.evaluate(()=>JSON.parse(window.diaryBatch()))
      }
      if(version===10)Object.assign(source[0],{type:'',note:'',updated:source[0].created})
      assert.deepEqual(records,source)
      console.log('IndexedDB version',version,'verified',records.length)
    }
  } finally { await browser.close() }
})().catch(e=>{console.error(e);process.exitCode=1})
