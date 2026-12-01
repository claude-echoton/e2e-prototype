// Bewusst ohne Abhängigkeiten und ohne Token-Validierung: nur Login-Ziel für Tests.
import { createServer } from 'node:http';
import { randomUUID } from 'node:crypto';
import { pathToFileURL } from 'node:url';

/**
 * @param {{ issuerUrl: string, clientId?: string, port?: number }} optionen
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
      let antwort;
      try {
        antwort = await fetch(`${issuerUrl}/protocol/openid-connect/token`, {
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
      if (!antwort.ok) {
        res.writeHead(401, { 'content-type': 'text/plain; charset=utf-8' }).end('Login fehlgeschlagen');
        return;
      }
      const { id_token } = await antwort.json();
      const claims = JSON.parse(Buffer.from(id_token.split('.')[1], 'base64url').toString());
      const neueSid = randomUUID();
      sessions.set(neueSid, claims.preferred_username);
      res.writeHead(302, {
        location: '/',
        'set-cookie': `dummy_session=${neueSid}; Path=/; HttpOnly; SameSite=Lax`,
      }).end();
      return;
    }

    const benutzer = sid ? sessions.get(sid) : undefined;
    if (!benutzer && url.pathname === '/') {
      // Wie eine App mit OIDC-Pflicht: Wer nicht angemeldet ist, landet in der Login-Maske.
      res.writeHead(302, { location: '/login' }).end();
      return;
    }
    const koerper = benutzer
      ? `<p id="benutzer">Angemeldet als ${benutzer.replace(/[&<>"]/g, (z) => `&#${z.charCodeAt(0)};`)}</p>`
      : '<a href="/login">Anmelden</a>';
    res
      .writeHead(200, { 'content-type': 'text/html; charset=utf-8' })
      .end(`<!doctype html><html lang="de"><body><h1>Dummy-App</h1>${koerper}</body></html>`);
  });

  await new Promise((fertig) => server.listen(port, '127.0.0.1', fertig));
  baseUrl = `http://localhost:${server.address().port}`;

  return {
    url: baseUrl,
    close: () => new Promise((fertig) => server.close(() => fertig())),
  };
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const issuerUrl = process.env.DUMMY_ISSUER_URL;
  if (!issuerUrl) {
    console.error('DUMMY_ISSUER_URL fehlt');
    process.exit(1);
  }
  const app = await startDummyApp({ issuerUrl, port: Number(process.env.PORT ?? 3000) });
  console.log(`Dummy-App läuft auf ${app.url}`);
}
