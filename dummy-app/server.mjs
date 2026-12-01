// Deliberately without dependencies and without token validation: only a login target for tests.
import { createServer } from 'node:http';
import { randomUUID } from 'node:crypto';
import { pathToFileURL } from 'node:url';

/**
 * @param {{ issuerUrl: string, clientId?: string, port?: number }} options
 * @returns {Promise<{ url: string, close: () => Promise<void> }>}
 */
export async function startDummyApp({ issuerUrl, clientId = 'dummy-app', port = 0 }) {
  const sessions = new Map();
  let baseUrl = '';

  const server = createServer(async (req, res) => {
    const url = new URL(req.url, baseUrl || 'http://localhost');
    const sid = /(?:^|;\s*)dummy_session=([^;]+)/.exec(req.headers.cookie ?? '')?.[1];

    if (url.pathname === '/login') {
      const auth = new URL(`${issuerUrl}/protocol/openid-connect/auth`);
      auth.search = new URLSearchParams({
        client_id: clientId,
        redirect_uri: `${baseUrl}/callback`,
        response_type: 'code',
        scope: 'openid',
      }).toString();
      res.writeHead(302, { location: auth.toString() }).end();
      return;
    }

    if (url.pathname === '/callback') {
      let response;
      try {
        response = await fetch(`${issuerUrl}/protocol/openid-connect/token`, {
          method: 'POST',
          headers: { 'content-type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({
            grant_type: 'authorization_code',
            client_id: clientId,
            code: url.searchParams.get('code') ?? '',
            redirect_uri: `${baseUrl}/callback`,
          }),
        });
      } catch {
        res.writeHead(502, { 'content-type': 'text/plain; charset=utf-8' }).end('IdP nicht erreichbar');
        return;
      }
      if (!response.ok) {
        res.writeHead(401, { 'content-type': 'text/plain; charset=utf-8' }).end('Login fehlgeschlagen');
        return;
      }
      const { id_token } = await response.json();
      const claims = JSON.parse(Buffer.from(id_token.split('.')[1], 'base64url').toString());
      const newSid = randomUUID();
      sessions.set(newSid, claims.preferred_username);
      res.writeHead(302, {
        location: '/',
        'set-cookie': `dummy_session=${newSid}; Path=/; HttpOnly; SameSite=Lax`,
      }).end();
      return;
    }

    const user = sid ? sessions.get(sid) : undefined;
    if (!user && url.pathname === '/') {
      // Like an app that requires OIDC: anyone not signed in lands on the login form.
      res.writeHead(302, { location: '/login' }).end();
      return;
    }
    const body = user
      ? `<p id="benutzer">Angemeldet als ${user.replace(/[&<>"]/g, (c) => `&#${c.charCodeAt(0)};`)}</p>`
      : '<a href="/login">Anmelden</a>';
    res
      .writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
      .end(`<!doctype html><html lang="de"><body><h1>Dummy-App</h1>${body}</body></html>`);
  });

  await new Promise((resolve) => server.listen(port, '127.0.0.1', resolve));
  baseUrl = `http://localhost:${server.address().port}`;

  return {
    url: baseUrl,
    close: () => new Promise((resolve) => server.close(() => resolve())),
  };
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const issuerUrl = process.env.DUMMY_ISSUER_URL;
  if (!issuerUrl) {
    console.error('DUMMY_ISSUER_URL is missing');
    process.exit(1);
  }
  const app = await startDummyApp({ issuerUrl, port: Number(process.env.PORT ?? 3000) });
  console.log(`Dummy app listening on ${app.url}`);
}
