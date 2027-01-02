import { expect, test } from '@playwright/test'

/** What the service reads of FlowMat's answers, and how FlowMat refuses. */
test('FlowMat answers as the adapters and the made-up FlowMat say it does', async ({ request }) => {
  const login = await request.post('/api/auth/login', { data: { userIdOrEmail: 'demo-owner', password: 'demo1234' } })
  expect(login.status(), await login.text()).toBe(200)
  const headers = { Authorization: `Bearer ${(await login.json()).data.accessToken}` }
  const api = async (method: string, path: string, data?: object) => {
    const answer = await request.fetch(path, { method, headers, data })
    return { status: answer.status(), data: (await answer.json()).data }
  }
  const projectId = (await api('POST', '/api/projects', { projectName: `Contract ${Date.now()}`, ownerId: 'demo-owner' })).data.projectId
  const item = (await api('POST', '/api/items', { projectId, itemCode: 'A-1', itemName: '가', itemType: 'finished_good', unitId: 'unit_ea' })).data
  await api('POST', '/api/holidays', { projectId, date: '2027-03-01', name: 'x' })

  const list = async (path: string) => (await api('GET', path)).data as object[]
  expect((await api('GET', '/api/users/me')).data).toMatchObject({ userId: 'demo-owner' })
  expect(await list('/api/projects')).toContainEqual(expect.objectContaining({ projectId, projectName: expect.any(String) }))
  expect((await api('GET', `/api/projects/${projectId}`)).data).toHaveProperty('timeZone')
  expect((await api('GET', `/api/projects/${projectId}/edition`)).data).toMatchObject({ mes: true })
  expect(await list(`/api/project-members?projectId=${projectId}`)).toEqual([expect.objectContaining({ userId: 'demo-owner', userName: 'Demo Owner', projectRole: 'owner' })])
  expect(await list(`/api/holidays?projectId=${projectId}`)).toEqual([expect.objectContaining({ date: '2027-03-01' })])
  expect(await list('/api/units?includeInactive=true')).toContainEqual(expect.objectContaining({ unitId: 'unit_ea', unitCode: expect.any(String) }))
  expect(await list(`/api/items?projectId=${projectId}`)).toEqual([expect.objectContaining({
    itemId: item.itemId, itemCode: 'A-1', itemName: '가', unitId: 'unit_ea', itemStatus: expect.stringMatching(/^active$/i), lotManageYn: 'N',
  })])

  for (const path of ['/api/projects/none/edition', '/api/project-members?projectId=none', '/api/items?projectId=none']) {
    expect((await api('GET', path)).status, path).toBe(404)
  }
  // Through the MES they are refused as FlowMat refuses them, never as a server error.
  const nonsense = { Authorization: 'Bearer nonsense' }
  for (const path of ['/api/users/me', `/mes-api/jobs?projectId=${projectId}`, '/mes-api/equipments/none']) {
    expect((await request.get(path)).status(), path).toBe(401)
    expect((await request.get(path, { headers: nonsense })).status(), path).toBe(401)
  }
  expect((await api('GET', '/mes-api/jobs?projectId=none')).status).toBe(404)
  expect((await api('GET', '/mes-api/equipments/none')).status).toBe(404)
})

test('a failed inspection holds its LOT in a real FlowMat, once', async ({ request }) => {
  const login = await request.post('/api/auth/login', { data: { userIdOrEmail: 'demo-owner', password: 'demo1234' } })
  const headers = { Authorization: `Bearer ${(await login.json()).data.accessToken}` }
  const api = async (method: string, path: string, data?: object) => {
    const answer = await request.fetch(path, { method, headers, data })
    const body = await answer.json()
    expect(answer.status(), `${method} ${path}: ${body.message}`).toBe(200)
    return body.data
  }
  const projectId = (await api('POST', '/api/projects', { projectName: `Hold ${Date.now()}`, ownerId: 'demo-owner' })).projectId
  const itemId = (await api('POST', '/api/items', { projectId, itemCode: 'L-1', itemName: '가', itemType: 'finished_good', unitId: 'unit_ea', lotManageYn: 'Y' })).itemId
  const lotId = (await api('POST', '/api/lots', { projectId, itemId, lotNo: 'LOT-1' })).lotId
  for (const location of ['A', 'B']) await api('POST', '/api/inventories', { projectId, itemId, lotId, location, quantity: 5 })
  await api('POST', `/mes-api/items/copy?projectId=${projectId}`)

  const body = { projectId, lotId, inspectionType: '외관', result: 'fail', quarantineLot: true, requestId: crypto.randomUUID() }
  const inspection = await api('POST', '/mes-api/quality-inspections', body)
  expect(inspection).toMatchObject({ lotNo: 'LOT-1', itemCode: 'L-1', hold: { status: 'held' } })
  // The whole LOT, both of its records.
  expect(await api('GET', `/api/lots/${lotId}`)).toMatchObject({ lotStatus: 'quarantined' })
  const records = await api('GET', `/api/inventories?projectId=${projectId}&itemId=${itemId}`) as { inventoryId: string; inventoryStatus: string }[]
  expect(records.map((one) => one.inventoryStatus)).toEqual(['quarantined', 'quarantined'])
  const moves = async () => (await api('GET', `/api/inventory-transactions?projectId=${projectId}`) as { transactionType: string; referenceId: string }[])
    .filter((one) => one.transactionType === 'quarantine' && one.referenceId === inspection.inspectionId)
  const once = (await moves()).length
  expect(once).toBeGreaterThan(0)
  expect((await api('POST', '/mes-api/quality-inspections', body)).inspectionId).toBe(inspection.inspectionId)
  expect(await moves()).toHaveLength(once)
  expect(await api('GET', `/mes-api/lot-holds?projectId=${projectId}`)).toEqual([])
})
