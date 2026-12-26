const assert = require('node:assert/strict')
const fs = require('node:fs')
const test = require('node:test')
const vm = require('node:vm')

const source = fs.readFileSync('app/src/main/java/dev/diptyk/launcher/wifidrop/WifiDropServer.kt', 'utf8')
const script = source.split('<script>')[1].split('</script>')[0].replace('__SYSTEMS__', '["nds"]')

function page() {
  const calls = []
  const actions = []
  const elements = new Map()
  const document = {
    createElement() {
      return { querySelector: () => ({}), appendChild() {} }
    },
    getElementById(id) {
      if (!elements.has(id)) {
        elements.set(id, { dataset: {}, appendChild: node => actions.push(node), classList: { contains: () => false } })
      }
      return elements.get(id)
    },
  }
  class Request {
    upload = {}
    open(method, url) { this.url = new URL(url, 'http://localhost') }
    setRequestHeader(key, value) { assert.equal(key, 'X-Diptyk-Code'); assert.equal(value, '12345678') }
    send(data) { this.data = data; calls.push(this) }
    abort() { if (this.onabort) this.onabort() }
    respond(payload, status = 200) { this.status = status; this.responseText = JSON.stringify(payload); this.onload() }
  }
  const context = vm.createContext({
    document, crypto: require('node:crypto').webcrypto, URLSearchParams, XMLHttpRequest: Request,
    AbortSignal: { timeout: () => ({ aborted: false }) },
    location: { hash: '#12345678' }, history: { replaceState() {} },
    fetch: (url, opts) => new Promise((resolve, reject) => {
      const record = {
        url, opts,
        respond: (payload, status = 200) =>
          resolve({ ok: status < 400, status, text: async () => JSON.stringify(payload) }),
        fail: () => reject(new TypeError('network lost')),
      }
      calls.push(record)
    }),
  })
  vm.runInContext(script, context)
  const file = { name: 'Demo.nds', size: 2 ** 32 + 40, slice: start => ({ start }) }
  return { calls, actions, elements, job: { file, index: 0 }, context }
}

async function settle() {
  for (let i = 0; i < 5; i++) await new Promise(resolve => setImmediate(resolve))
}

test('resume the original browser file at the confirmed offset beyond 4 GiB', async () => {
  const { calls, actions, job, context } = page()
  const first = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  assert.equal(calls[1].data.start, 0)
  calls[1].onerror()
  assert.equal(await first, 'rejected')
  actions.find(a => a.textContent === 'Reprendre').onclick()
  const offset = 2 ** 32 + 5
  calls[2].respond({ offset })
  assert.equal(calls[3].data.start, offset)
  assert.equal(calls[3].url.searchParams.get('id'), calls[0].url.searchParams.get('id'))
  calls[3].respond({ complete: true })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(calls[4]?.url, '/finish')
})

test('explicit cancellation discards the partial associated with the tab', async () => {
  const { calls, actions, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  calls[1].onerror()
  await started
  actions.find(a => a.textContent === 'Annuler').onclick()
  assert.equal(calls[2].url, '/resume?id=' + calls[0].url.searchParams.get('id') + '&cancel=1')
  assert.equal(calls[2].opts.headers['X-Diptyk-Code'], '12345678')
})

test('a cancellation confirmed complete never shows a published upload as cancelled', async () => {
  const { calls, actions, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  calls[1].onerror()
  assert.equal(await started, 'rejected')
  actions.find(a => a.textContent === 'Annuler').onclick()
  calls[2].respond({ complete: true })
  await settle()
  const st = elements.get('st-0')
  assert.equal(st.className, 'st ok')
  assert.equal(st.textContent, 'OK')
  assert.equal(st.dataset.done, '1')
})

test('a cancellation confirmed cancelled clears the staged partial', async () => {
  const { calls, actions, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  calls[1].onerror()
  await started
  actions.find(a => a.textContent === 'Annuler').onclick()
  calls[2].respond({ cancelled: true })
  await settle()
  assert.equal(elements.get('st-0').textContent, 'Annulé')
})

test('a cancellation lost to the network reports an unknown state and keeps resume', async () => {
  const { calls, actions, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  calls[1].onerror()
  await started
  actions.find(a => a.textContent === 'Annuler').onclick()
  calls[2].fail()
  await settle()
  assert.equal(elements.get('st-0').textContent, 'État du transfert inconnu · réessaie')
  assert.ok(actions.some(a => a.textContent === 'Reprendre'))
})

test('a late abort after the server published resolves as completed', async () => {
  const { calls, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ offset: 0 })
  calls[1].onabort()
  calls[2].respond({ complete: true })
  assert.equal(await started, 'ok')
  assert.equal(elements.get('st-0').textContent, 'OK')
})

test('a busy transfer is reported distinctly from a changed request', async () => {
  const { calls, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ error: 'busy' }, 409)
  assert.equal(await started, 'rejected')
  assert.equal(elements.get('st-0').textContent, 'Transfert déjà en cours · réessaie dans un instant')
})

test('the slot limit explains what to do next', async () => {
  const { calls, elements, job, context } = page()
  const started = context.uploadOne(job)
  calls[0].respond({ error: 'limit', limit: 4, idleMinutes: 30 }, 409)
  assert.equal(await started, 'rejected')
  const text = elements.get('st-0').textContent
  assert.match(text, /4 transferts/)
  assert.match(text, /30 min/)
  assert.doesNotMatch(text, /onglet/)
})

function batchOfOne() {
  const harness = page()
  const { calls, elements } = harness
  const gameFile = { name: 'Demo.nds', size: 2 ** 32 + 40, slice: start => ({ start }) }
  elements.get('file').onchange({ target: { files: [gameFile] } })
  const sendLoop = elements.get('send').onclick()
  calls[0].respond({ offset: 0 })
  assert.equal(calls[1].data.start, 0)
  return { harness, sendLoop, gameId: calls[0].url.searchParams.get('id') }
}

function batchCancelledWithLostResponse() {
  const { harness, sendLoop, gameId } = batchOfOne()
  harness.elements.get('cancel').onclick()
  return { harness, sendLoop, gameId }
}

test('a lost cancellation response during a batch settles the send loop and keeps the retry id', async () => {
  const { harness, sendLoop, gameId } = batchCancelledWithLostResponse()
  const { calls, actions, elements } = harness
  calls[2].fail()
  await settle()
  calls[3].fail()
  const outcome = await Promise.race([
    sendLoop.then(() => 'settled'),
    new Promise(resolve => setTimeout(() => resolve('hung'), 2000)),
  ])
  assert.equal(outcome, 'settled')
  assert.equal(elements.get('st-0').textContent, 'État du transfert inconnu · réessaie')
  assert.equal(elements.get('send').disabled, false)
  assert.match(elements.get('summary').textContent, /État inconnu pour 1 fichier/)
  assert.doesNotMatch(elements.get('summary').textContent, /Terminé : 1 \/ 1/)
  const before = calls.length
  actions.filter(a => a.textContent === 'Reprendre').pop().onclick()
  await settle()
  assert.ok(calls.length > before)
  assert.equal(calls[before].url.searchParams.get('id'), gameId)
  assert.equal(calls[before].data, null)
  calls[before].respond({ complete: true })
  await settle()
  assert.equal(elements.get('st-0').textContent, 'OK')
  calls[before + 1].respond({ status: 'ok' })
  await settle()
  assert.match(elements.get('summary').textContent, /[Tt]ransfert terminé/)
})

test('a cancellation confirmed complete during finalization reports success, not a cancelled batch', async () => {
  const { harness, sendLoop } = batchOfOne()
  const { calls, elements } = harness
  elements.get('cancel').onclick()
  assert.equal(elements.get('summary').textContent, 'Annulation en cours…')
  calls[2].respond({ complete: true })
  await settle()
  calls[3].respond({ status: 'ok' })
  await sendLoop
  const summary = elements.get('summary').textContent
  assert.match(summary, /Terminé : 1 \/ 1/)
  assert.doesNotMatch(summary, /Annulé/)
  assert.equal(elements.get('st-0').textContent, 'OK')
})

test('cancelling one file leaves previously interrupted rows untouched', async () => {
  const harness = page()
  const { calls, elements } = harness
  const mk = name => ({ name, size: 2 ** 32 + 40, slice: start => ({ start }) })
  elements.get('file').onchange({ target: { files: [mk('A.nds'), mk('B.nds')] } })
  const sendLoop = elements.get('send').onclick()
  calls[0].respond({ offset: 0 })
  calls[1].onerror()
  await settle()
  calls[2].respond({ offset: 0 })
  elements.get('cancel').onclick()
  calls[4].respond({ cancelled: true })
  await settle()
  calls[5].respond({ status: 'ok' })
  await sendLoop
  assert.equal(elements.get('st-0').textContent, 'Connexion interrompue')
  assert.equal(elements.get('st-1').textContent, 'Annulé')
  assert.match(elements.get('summary').textContent, /Annulé · 0 \/ 2/)
})

test('a completion confirmed late after the send loop settled corrects the summary', async () => {
  const { harness, sendLoop } = batchCancelledWithLostResponse()
  const { calls, actions, elements } = harness
  calls[2].fail()
  await settle()
  calls[3].fail()
  await Promise.race([sendLoop, new Promise(resolve => setTimeout(resolve, 2000))])
  actions.filter(a => a.textContent === 'Annuler').pop().onclick()
  const cancelAgain = calls[calls.length - 1]
  assert.equal(cancelAgain.url, '/resume?id=' + calls[0].url.searchParams.get('id') + '&cancel=1')
  cancelAgain.respond({ complete: true })
  await settle()
  assert.equal(elements.get('st-0').className, 'st ok')
  assert.equal(elements.get('st-0').textContent, 'OK')
  assert.match(elements.get('summary').textContent, /entre-temps/)
  assert.doesNotMatch(elements.get('summary').textContent, /0 \/ 1/)
})
