/** Marke der Skip-Annotation, an der der Reporter das Ende am dataReady erkennt. */
export const DATEN_BEREIT_MARKE = 'basis:daten-bereit';

export function istDatenModus(env: NodeJS.ProcessEnv = process.env): boolean {
  return env.BASIS_DATEN_MODUS === '1';
}
