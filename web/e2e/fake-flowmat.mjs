// Answers the few FlowMat calls this service and its screens make. The password is ignored and the token is the user's id.
import { createServer } from 'node:http'

// A new project for each run, so a run does not meet what an earlier one left in the database.
const project = process.env.PROJECT ?? 'p1'
const roles = { kim: 'owner', lee: 'editor' }

// One LOT with two stock records, and whether stock movements are answered: a test turns that off at /control?down=1.
const lot = { lotId: `lot-${project}`, projectId: project, itemId: `oil-${project}`, lotNo: 'OIL-7', lotStatus: 'available' }
const movements = new Set()
let down = false

createServer((request, response) => {
  const url = new URL(request.url, 'http://fake')
  const answer = (status, data, headers = {}) => {
    response.writeHead(status, { 'Content-Type': 'application/json', ...headers })
    response.end(JSON.stringify({ success: status < 400, data, message: status < 400 ? null : 'refused' }))
  }
  if (url.pathname === '/control') {
    down = url.searchParams.get('down') === '1'
    lot.lotStatus = 'available'
    return answer(200, null)
  }
  const user = request.headers.authorization?.slice('Bearer '.length)
  if (!url.pathname.startsWith('/api/') && url.pathname !== '/control') {
    response.writeHead(200, { 'Content-Type': 'text/html' })
    return response.end('<title>made-up FlowMat</title>')
  }
  if (url.pathname === '/api/auth/csrf') return answer(200, 'csrf')
  if (url.pathname === '/api/auth/login') {
    let body = ''
    request.on('data', (part) => { body += part })
    request.on('end', () => {
      const id = JSON.parse(body).userIdOrEmail
      if (!roles[id]) return answer(401, null)
      answer(200, { accessToken: id }, { 'Set-Cookie': `flowmat_rt=${id}; Path=/api/auth; HttpOnly` })
    })
    return
  }
  if (url.pathname === '/api/auth/refresh') {
    const id = /flowmat_rt=(\w+)/.exec(request.headers.cookie ?? '')?.[1]
    return roles[id] ? answer(200, { accessToken: id }) : answer(401, null)
  }
  if (url.pathname === '/api/auth/logout') return answer(200, null, { 'Set-Cookie': 'flowmat_rt=; Path=/api/auth; Max-Age=0' })
  if (!roles[user]) return answer(401, null)
  if (url.pathname === '/api/users/me') return answer(200, { userId: user })
  if (url.pathname === '/api/projects') return answer(200, [{ projectId: project, projectName: '한빛 공장', projectStatus: 'active' }])
  if (/^\/api\/projects\/[^/]+$/.test(url.pathname)) return answer(200, { projectId: project, timeZone: 'Asia/Seoul' })
  if (url.pathname === '/api/holidays') return answer(200, [])
  if (/^\/api\/projects\/[^/]+\/edition$/.test(url.pathname)) return answer(200, { erp: true, mes: true, flow: true })
  if (url.pathname === '/api/project-members') return answer(200, Object.entries(roles).map(([userId, projectRole]) => ({ userId, projectRole, userName: userId === 'kim' ? '김공장' : null })))
  if (url.pathname === '/api/units') return answer(200, [{ unitId: 'u1', unitCode: 'EA' }])
  if (url.pathname === '/api/items') {
    return answer(200, [{ itemId: `bolt-${project}`, itemCode: 'M-1', itemName: '볼트', unitId: 'u1', itemStatus: 'active', lotManageYn: 'N' },
      { itemId: lot.itemId, itemCode: 'M-2', itemName: '절삭유', unitId: 'u1', itemStatus: 'active', lotManageYn: 'Y' }])
  }
  if (url.pathname === '/api/lots') return answer(200, url.searchParams.get('itemId') === lot.itemId ? [lot] : [])
  if (url.pathname === `/api/lots/${lot.lotId}`) return answer(200, lot)
  if (url.pathname === '/api/inventories') return answer(200, ['a', 'b'].map((one) => ({ inventoryId: one, lotId: lot.lotId })))
  if (url.pathname === '/api/inventory-transactions' && request.method === 'POST') {
    let body = ''
    request.on('data', (part) => { body += part })
    request.on('end', () => {
      if (down) return answer(503, null)
      movements.add(JSON.parse(body).requestId)
      lot.lotStatus = 'quarantined'
      answer(200, {})
    })
    return
  }
  answer(404, null)
}).listen(Number(process.env.PORT ?? 8190), process.env.HOST ?? '127.0.0.1')
