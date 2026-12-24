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
    createElement() { return {} },
    getElementById(id) {
      if (!elements.has(id)) elements.set(id, { dataset: {}, appendChild: node => actions.push(node) })
      return elements.get(id)
    },
  }
  class Request {
    upload = {}
    open(method, url) { this.url = new URL(url, 'http://localhost') }
    setRequestHeader(key, value) { assert.equal(key, 'X-Diptyk-Code'); assert.equal(value, '12345678') }
    send(data) { this.data = data; calls.push(this) }
    respond(payload) { this.status = 200; this.responseText = JSON.stringify(payload); this.onload() }
  }
  const context = vm.createContext({
    document, crypto: require('node:crypto').webcrypto, URLSearchParams, XMLHttpRequest: Request,
    location: { hash: '#12345678' }, history: { replaceState() {} },
    fetch: async (url, opts) => { calls.push({ url, opts }); return { ok: true } },
  })
  vm.runInContext(script, context)
  const file = { name: 'Demo.nds', size: 2 ** 32 + 40, slice: start => ({ start }) }
  return { calls, actions, job: { file, index: 0 }, context }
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
