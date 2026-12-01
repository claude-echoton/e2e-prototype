export function check() {
  return true;
}

export function undo() {
  throw new Error('Gegenschritt kaputt');
}
