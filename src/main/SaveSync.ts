import { createCipheriv, createDecipheriv, createHash, randomBytes } from 'node:crypto';
import fs from 'node:fs/promises';
import { createServer, type Server, type Socket } from 'node:net';
import { networkInterfaces } from 'node:os';
import { join } from 'node:path';
import type { SaveSyncDirection, SaveSyncStatus } from '../shared/types.js';
import { isGbaState } from './PortableState.js';

const PORT = 43179;
const MAX_LINE = 768 * 1024;
const BATTERY_SIZES = new Set([512, 8192, 32768, 65536, 131072]);

export const saveDigest = (bytes: Uint8Array): string => createHash('sha256').update(bytes).digest('hex');

function privateAddress(address: string): boolean {
  const [first, second] = address.split('.').map(Number);
  return first === 10 || (first === 192 && second === 168) || (first === 172 && second >= 16 && second <= 31);
}

interface Transfer {
  direction: SaveSyncDirection;
  slot?: number;
  rom: string;
  bytes: Buffer | null;
  receive: (bytes: Buffer, base: string) => Promise<boolean>;
}

export class SaveSync {
  private server?: Server;
  private timer?: ReturnType<typeof setTimeout>;
  private sockets = new Set<Socket>();
  private status: SaveSyncStatus = { state: 'idle' };
  private busy = false;

  constructor(private directory: string) {}

  getStatus(): SaveSyncStatus { return this.status; }

  stop(): void {
    if (this.busy) return;
    this.clearListener();
    this.status = { state: 'idle' };
  }

  private clearListener(): void {
    clearTimeout(this.timer);
    this.server?.close();
    this.server = undefined;
    for (const socket of this.sockets) socket.destroy();
    this.sockets.clear();
  }

  private async key(): Promise<Buffer> {
    const file = join(this.directory, 'save-sync.key');
    try { await fs.writeFile(file, randomBytes(32), { flag: 'wx', mode: 0o600 }); }
    catch (error) { if ((error as NodeJS.ErrnoException).code !== 'EEXIST') throw error; }
    const key = await fs.readFile(file);
    if (key.length !== 32) throw new Error('Invalid pairing key');
    return key;
  }

  async start(transfer: Transfer): Promise<SaveSyncStatus> {
    if (this.busy || this.server) return this.status;
    const addresses = Object.entries(networkInterfaces())
      .sort(([a], [b]) => Number(/wi-fi|wlan|wireless/i.test(b)) - Number(/wi-fi|wlan|wireless/i.test(a)))
      .flatMap(([name, entries]) => (entries ?? [])
        .filter(entry => entry.family === 'IPv4' && !entry.internal && privateAddress(entry.address))
        .map(entry => ({ name, address: entry.address })));
    if (!addresses.length) return this.status = { state: 'no-network' };
    if (transfer.direction === 'phone' && !transfer.bytes) return this.status = { state: 'missing' };
    this.busy = true;
    try {
      const key = await this.key();
      const server = createServer(socket => this.connect(socket, key, transfer));
      this.server = server;
      server.maxConnections = 8;
      await new Promise<void>((resolve, reject) => {
        server.once('error', reject);
        server.listen(PORT, '0.0.0.0', resolve);
      });
      const expire = () => {
        if (this.busy) { this.timer = setTimeout(expire, 1000); return; }
        this.clearListener();
        this.status = { state: 'expired' };
      };
      this.timer = setTimeout(expire, 5 * 60_000);
      return this.status = {
        state: 'waiting', direction: transfer.direction, slot: transfer.slot,
        endpoints: addresses.map(({ name, address }) => ({ name, code: `${address}:${PORT}/${key.toString('base64url')}` })),
      };
    } catch {
      this.clearListener();
      return this.status = { state: 'error' };
    } finally { this.busy = false; }
  }

  private connect(socket: Socket, key: Buffer, transfer: Transfer): void {
    this.sockets.add(socket);
    socket.on('error', () => socket.destroy());
    socket.on('close', () => this.sockets.delete(socket));
    socket.setTimeout(10_000, () => socket.destroy());
    const challenge = randomBytes(16).toString('hex');
    socket.write(`${challenge}\n`);
    let line = '';
    socket.setEncoding('ascii');
    const read = (chunk: string): void => {
      line += chunk;
      if (line.length > MAX_LINE) { socket.destroy(); return; }
      const end = line.indexOf('\n');
      if (end < 0) return;
      socket.off('data', read);
      void this.respond(socket, key, challenge, line.slice(0, end), transfer);
    };
    socket.on('data', read);
  }

  private async respond(socket: Socket, key: Buffer, challenge: string, line: string, transfer: Transfer): Promise<void> {
    let request: { rom?: string; action?: string; data?: string; base?: string; kind?: string };
    try {
      const encoded = Buffer.from(line, 'base64url');
      const decipher = createDecipheriv('aes-256-gcm', key, encoded.subarray(0, 12));
      decipher.setAAD(Buffer.from(`gba-sync/1/request/${challenge}`));
      decipher.setAuthTag(encoded.subarray(12, 28));
      request = JSON.parse(Buffer.concat([decipher.update(encoded.subarray(28)), decipher.final()]).toString());
      if (!request || typeof request !== 'object') throw new Error('Invalid request');
    } catch { socket.destroy(); return; }

    let response: { status: string; data?: string } = { status: 'wrong-direction' };
    let complete = false;
    if (this.busy || this.status.state !== 'waiting') response = { status: 'busy' };
    else if (request.rom !== transfer.rom) response = { status: 'different-rom' };
    else if ((request.kind === 'state') !== (transfer.slot !== undefined)) response = { status: 'wrong-direction' };
    else if (transfer.direction === 'phone' && transfer.bytes) {
      if (request.action === 'download') response = { status: 'ok', data: transfer.bytes.toString('base64') };
      if (request.action === 'done' && request.data === saveDigest(transfer.bytes)) {
        response = { status: 'ok' };
        complete = true;
      }
    } else if (transfer.direction === 'desktop' && request.action === 'upload' && typeof request.data === 'string') {
      const bytes = Buffer.from(request.data, 'base64');
      if (transfer.slot === undefined ? BATTERY_SIZES.has(bytes.length) : isGbaState(bytes)) {
        this.busy = true;
        socket.setTimeout(120_000);
        try {
          complete = await transfer.receive(bytes, typeof request.base === 'string' ? request.base : '');
          response = { status: complete ? 'ok' : 'cancelled' };
        } catch { response = { status: 'error' }; }
        finally { this.busy = false; }
      } else response = { status: 'invalid-save' };
    }
    const iv = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', key, iv);
    cipher.setAAD(Buffer.from(`gba-sync/1/response/${challenge}`));
    const payload = Buffer.concat([cipher.update(JSON.stringify(response)), cipher.final()]);
    if (complete) {
      this.status = { state: 'complete' };
      this.sockets.delete(socket);
      this.clearListener();
    }
    socket.end(`${Buffer.concat([iv, cipher.getAuthTag(), payload]).toString('base64url')}\n`);
  }
}
