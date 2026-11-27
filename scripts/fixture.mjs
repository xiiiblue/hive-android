import { createServer } from 'node:http';

const port = Number(process.env.HIVE_MOBILE_FIXTURE_PORT ?? 18765);
const server = createServer((request, response) => {
  const match = /^\/(alpha|beta|gamma)\/m\/(?:me)?\/?$/.exec(request.url ?? '');
  if (!match) {
    response.writeHead(404).end('Page not found');
    return;
  }
  const site = match[1];
  response.writeHead(200, {
    'content-type': 'text/html; charset=utf-8',
    'cache-control': 'no-store',
  });
  response.end(`<!doctype html>
<html lang="en"><head><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${site}</title><style>body{padding:24px;font:20px system-ui}button{display:block;margin:20px 0;padding:12px}</style></head>
<body><h1>Site ${site}</h1><p id="session"></p>
<button type="button" id="login">Sign in ${site}</button>
<button type="button" id="download">Download sample</button>
<button type="button" id="profile">Personal</button>
<button type="button" id="chat">Chat</button>
<script>
  const site = ${JSON.stringify(site)};
  const show = () => { document.querySelector('#session').textContent = 'Session ' + (localStorage.getItem('session') || 'none'); };
  document.querySelector('#login').onclick = () => { localStorage.setItem('session', site); show(); };
  document.querySelector('#download').onclick = () => {
    const url = URL.createObjectURL(new Blob(['HiveMobile sample\\n'], { type: 'text/plain' }));
    const link = Object.assign(document.createElement('a'), { href: url, download: 'hive-mobile-sample.txt' });
    document.body.append(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 0);
  };
  const changePage = (path, title) => {
    history.pushState(null, '', '/' + site + '/m/' + path);
    document.querySelector('h1').textContent = title + ' ' + site;
  };
  document.querySelector('#profile').onclick = () => changePage('me', 'Personal');
  document.querySelector('#chat').onclick = () => changePage('', 'Site');
  show();
</script></body></html>`);
});
server.listen(port, '127.0.0.1', () => console.log(`Fixture http://localhost:${port}`));
