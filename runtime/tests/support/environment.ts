import { GenericContainer, Wait, type StartedTestContainer } from 'testcontainers';
import { fileURLToPath } from 'node:url';
import { startDummyApp } from '../../../dummy-app/server.mjs';

const REALM_FILE = fileURLToPath(new URL('../../../dummy-app/realm.json', import.meta.url));
const KEYCLOAK_IMAGE = 'quay.io/keycloak/keycloak:26.3.3';

export interface Environment {
  appUrl: string;
  stop(): Promise<void>;
}

export async function startEnvironment(): Promise<Environment> {
  const keycloak: StartedTestContainer = await new GenericContainer(KEYCLOAK_IMAGE)
    .withCommand(['start-dev', '--import-realm'])
    .withCopyFilesToContainer([{ source: REALM_FILE, target: '/opt/keycloak/data/import/realm.json' }])
    .withExposedPorts(8080)
    .withWaitStrategy(Wait.forHttp('/realms/dummy', 8080))
    .withStartupTimeout(120_000)
    .start();

  const issuerUrl = `http://${keycloak.getHost()}:${keycloak.getMappedPort(8080)}/realms/dummy`;
  const app = await startDummyApp({ issuerUrl });

  return {
    appUrl: app.url,
    async stop() {
      await app.close();
      await keycloak.stop();
    },
  };
}
