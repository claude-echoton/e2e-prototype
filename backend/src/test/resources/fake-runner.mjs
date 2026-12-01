// Stand-in for Playwright Test in backend tests: prints the content of the "spec file" and executes directives.
// Directives: #sleep <ms>, #exit <n>, #env <NAME>, #loopback <json>, #loopback-wrong-token <json>, #undo <json>, #undo-rejection <json> (expects 400), #data-ready
// Undo run (BASIS_UNDO_RUN_LOG set): reports one result per entry according to params.behavior (ok, deviating, error, hangs).
import { readFileSync } from 'node:fs';

if (process.env.BASIS_UNDO_RUN_LOG) {
  const entries = JSON.parse(readFileSync(process.env.BASIS_UNDO_RUN_LOG, 'utf8'));
  let failed = 0;
  console.log(JSON.stringify({ basis: 1, type: 'start' }));
  for (const e of entries) {
    const behavior = e.params?.behavior ?? 'ok';
    if (behavior === 'hangs') {
      await new Promise((r) => setTimeout(r, 60_000));
    }
    const status = behavior === 'deviating' ? 'skipped' : behavior === 'error' ? 'failed' : 'reverted';
    if (status === 'failed') failed++;
    const response = await fetch(`${process.env.BASIS_LOOPBACK_URL}/internal/runs/${process.env.BASIS_RUN_ID}/events`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${process.env.BASIS_RUN_TOKEN}` },
      body: JSON.stringify({ basis: 1, type: 'undo-result', nr: e.nr, objectType: e.objectType, id: e.id, status, message: status === 'reverted' ? undefined : behavior }),
    });
    if (response.status !== 204) {
      console.error(`Undo result returned ${response.status}`);
      process.exit(9);
    }
  }
  console.log(JSON.stringify(failed
    ? { basis: 1, type: 'end', status: 'failed', error: { errorClass: 'assertion', message: `${failed} objects not reverted` } }
    : { basis: 1, type: 'end', status: 'passed' }));
  process.exit(failed ? 1 : 0);
}

// The backend passes the path as an anchored regex (/path\.spec\.ts$)
const spec = process.argv[process.argv.length - 1].replace(/^\//, '').replace(/\$$/, '').replace(/\\(.)/g, '$1');
const lines = readFileSync(spec, 'utf8').split('\n');

const post = (body, token, target = 'events') =>
  fetch(`${process.env.BASIS_LOOPBACK_URL}/internal/runs/${process.env.BASIS_RUN_ID}/${target}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body,
  });

for (const line of lines) {
  if (line.startsWith('#sleep ')) {
    await new Promise((r) => setTimeout(r, Number(line.slice(7))));
  } else if (line.startsWith('#exit ')) {
    process.exit(Number(line.slice(6)));
  } else if (line === '#data-ready') {
    if (process.env.BASIS_DATA_MODE === '1') {
      console.log(JSON.stringify({ basis: 1, type: 'end', status: 'passed' }));
      process.exit(0);
    }
  } else if (line.startsWith('#env ')) {
    const name = line.slice(5);
    console.log(JSON.stringify({ basis: 1, type: 'log', text: `${name}=${process.env[name] ?? '-'}` }));
  } else if (line.startsWith('#loopback ')) {
    const response = await post(line.slice(10), process.env.BASIS_RUN_TOKEN);
    if (response.status !== 204) {
      console.error(`Loopback returned ${response.status}`);
      process.exit(9);
    }
  } else if (line.startsWith('#undo ')) {
    const response = await post(line.slice(6), process.env.BASIS_RUN_TOKEN, 'undo');
    if (response.status !== 204) {
      console.error(`Undo returned ${response.status}`);
      process.exit(9);
    }
  } else if (line.startsWith('#undo-rejection ')) {
    const response = await post(line.slice(16), process.env.BASIS_RUN_TOKEN, 'undo');
    if (response.status !== 400) {
      console.error(`Invalid undo entry returned ${response.status}`);
      process.exit(9);
    }
  } else if (line.startsWith('#loopback-wrong-token ')) {
    const response = await post(line.slice(22), 'wrong');
    if (response.status !== 401) {
      console.error(`Wrong token returned ${response.status}`);
      process.exit(9);
    }
  } else if (line.startsWith('!')) {
    console.error(line.slice(1));
  } else if (line.trim()) {
    console.log(line);
  }
}
