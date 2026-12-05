import { inflateSync } from 'node:zlib';

const GBA_SIZE = 0x61000;
const PNG = Buffer.from('89504e470d0a1a0a', 'hex');

export function isGbaState(state: Buffer): boolean {
  if (state.length !== GBA_SIZE) return false;
  const version = state.readUInt32LE(0);
  return version >= 0x01000007 && version <= 0x0100000b;
}

export function portableGbaState(file: Buffer): Buffer | null {
  if (isGbaState(file)) return file;
  if (!file.subarray(0, PNG.length).equals(PNG)) return null;
  for (let offset = PNG.length; offset + 12 <= file.length;) {
    const size = file.readUInt32BE(offset);
    const end = offset + 8 + size;
    if (end + 4 > file.length) return null;
    if (file.toString('ascii', offset + 4, offset + 8) === 'gbAs') {
      try {
        const state = inflateSync(file.subarray(offset + 8, end), { maxOutputLength: GBA_SIZE });
        return isGbaState(state) ? state : null;
      } catch { return null; }
    }
    offset = end + 4;
  }
  return null;
}
