// The one origin of a deployment: FlowMat's screens at /, the MES's at /mes/, and their services at /api and /mes-api. Serves built files.
//   one-origin.mjs <port> <FlowMat dist> <MES dist> <FlowMat service port> <MES service port>
import { createReadStream, statSync } from 'node:fs'
import { createServer, request as ask } from 'node:http'
import { extname, join, normalize } from 'node:path'

const [port, flowmatDist, mesDist, flowmatPort, mesPort] = process.argv.slice(2)
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.json': 'application/json' }

function pass(request, response, toPort, path) {
  const onward = ask({ host: '127.0.0.1', port: toPort, method: request.method, path, headers: request.headers }, (answer) => {
    response.writeHead(answer.statusCode, answer.headers)
    answer.pipe(response)
  })
  onward.on('error', () => response.writeHead(502).end())
  response.on('close', () => onward.destroy())
  request.pipe(onward)
}

function file(response, dist, path) {
  const isFile = (one) => { try { return statSync(one).isFile() } catch { return false } }
  const wanted = join(dist, normalize(decodeURIComponent(path)))
  const found = wanted.startsWith(dist) && isFile(wanted) ? wanted : join(dist, 'index.html')
  response.writeHead(200, { 'Content-Type': TYPES[extname(found)] ?? 'application/octet-stream' })
  createReadStream(found).pipe(response)
}

createServer((request, response) => {
  const path = new URL(request.url, 'http://any').pathname
  if (path.startsWith('/mes-api/')) return pass(request, response, mesPort, request.url.replace('/mes-api/', '/api/'))
  if (path.startsWith('/api/')) return pass(request, response, flowmatPort, request.url)
  if (path === '/mes') return response.writeHead(308, { Location: '/mes/' }).end()
  if (path.startsWith('/mes/')) return file(response, mesDist, path.slice('/mes'.length))
  return file(response, flowmatDist, path)
}).listen(Number(port), '127.0.0.1')
