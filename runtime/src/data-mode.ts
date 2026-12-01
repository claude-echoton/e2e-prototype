/** Skip-annotation marker the reporter uses to detect the end of a run at `dataReady`. */
export const DATA_READY_MARKER = 'basis:data-ready';

export function isDataMode(env: NodeJS.ProcessEnv = process.env): boolean {
  return env.BASIS_DATA_MODE === '1';
}
