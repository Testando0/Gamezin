'use strict';
/**
 * REDGOV Online - servidor multiplayer com codigo de sala de 6 digitos.
 *
 * Sem dependencias: HTTP + WebSocket (RFC 6455) na mao, igual ao servidor
 * local embutido no jogo, mas publico: o jogador nunca ve link nenhum.
 *
 * Protocolo (JSON):
 *   cliente -> {type:"create_room", id, username, shirt}
 *   servidor -> {type:"room_created", room:"123456", onlineCount}
 *   cliente -> {type:"join_room", room:"123456", id, username, shirt}
 *   servidor -> {type:"welcome", room, onlineCount}  ou  {type:"error", message}
 *   cliente -> {type:"state"|"chat"|"horn", ...}  (repassado para a sala)
 *   state 2.6 traz veh/seat/vehKind/spd (aditivo): o servidor arbitra o
 *   banco — dois jogadores no mesmo veh:seat, o segundo recebe
 *   {type:"seat_denied", veh, seat} e o state dele nao e repassado.
 *   cliente -> {type:"ping", ts}  servidor -> {type:"pong", ts, onlineCount}
 *   servidor -> {type:"join"|"leave", id, username} para os outros da sala
 *   voz P2P (WebRTC): cliente -> {type:"voice_offer"|"voice_answer"|
 *     "voice_ice"|"voice_join"|"voice_leave", to, ...} repassado SO para o
 *     peer "to" da mesma sala, com "from" reescrito pelo servidor. O audio
 *     nunca passa pelo servidor: e peer-to-peer entre os celulares.
 */
const http = require('http');
const crypto = require('crypto');

const PORT = process.env.PORT || 10000;
const MAX_PLAYERS_PER_ROOM = 20;
const MAX_MESSAGE_BYTES = 64 * 1024;
const MAX_VOICE_MESSAGE_BYTES = 32 * 1024; // SDP/ICE cabem folgados
const VOICE_TYPES = new Set(['voice_offer', 'voice_answer', 'voice_ice', 'voice_join', 'voice_leave']);

/** @type {Map<string, Set<object>>} codigo -> clientes */
const rooms = new Map();

/** 2.6: banco ocupado por sala: codigo -> Map("veh:seat" -> {client, ts}) */
const seatClaims = new Map();
const SEAT_CLAIM_TTL_MS = 4000; // state chega a ~15Hz / heartbeat 0.9s

function releaseSeatClaims(client) {
  if (!client.room) return;
  const claims = seatClaims.get(client.room);
  if (!claims) return;
  for (const [key, claim] of claims) {
    if (claim.client === client) claims.delete(key);
  }
  if (claims.size === 0) seatClaims.delete(client.room);
}

function generateRoomCode() {
  for (let attempt = 0; attempt < 200; attempt++) {
    const code = String(crypto.randomInt(100000, 1000000));
    if (!rooms.has(code)) return code;
  }
  return null;
}

function roomCount(code) {
  const set = rooms.get(code);
  return set ? set.size : 0;
}

function sendJson(client, obj) {
  sendFrame(client.socket, 0x1, Buffer.from(JSON.stringify(obj), 'utf8'));
}

function broadcast(code, obj, except) {
  const set = rooms.get(code);
  if (!set) return;
  const payload = Buffer.from(JSON.stringify(obj), 'utf8');
  for (const client of set) {
    if (client !== except) sendFrame(client.socket, 0x1, payload);
  }
}

function leaveRoom(client) {
  if (!client.room) return;
  releaseSeatClaims(client);
  const code = client.room;
  const set = rooms.get(code);
  client.room = null;
  if (set) {
    set.delete(client);
    if (set.size === 0) rooms.delete(code);
    else broadcast(code, { type: 'leave', id: client.id, username: client.username }, null);
  }
}

function joinRoom(client, code) {
  let set = rooms.get(code);
  if (!set) {
    set = new Set();
    rooms.set(code, set);
  }
  leaveRoom(client);
  client.room = code;
  set.add(client);
  broadcast(code, { type: 'join', id: client.id, username: client.username }, client);
  return set.size;
}

function handleMessage(client, text) {
  let msg;
  try {
    msg = JSON.parse(text);
  } catch (_) {
    return;
  }
  if (!msg || typeof msg.type !== 'string') return;

  if (msg.type === 'create_room') {
    client.id = String(msg.id || client.id || '').slice(0, 64);
    client.username = String(msg.username || 'Jogador').slice(0, 24);
    const code = generateRoomCode();
    if (!code) {
      sendJson(client, { type: 'error', message: 'Servidor lotado de salas, tente de novo.' });
      return;
    }
    const count = joinRoom(client, code);
    sendJson(client, { type: 'room_created', room: code, onlineCount: count });
    return;
  }

  if (msg.type === 'join_room' || msg.type === 'join') {
    client.id = String(msg.id || client.id || '').slice(0, 64);
    client.username = String(msg.username || 'Jogador').slice(0, 24);
    const code = String(msg.room || '').trim();
    if (!/^\d{6}$/.test(code) || !rooms.has(code)) {
      sendJson(client, { type: 'error', message: 'Sala nao encontrada. Confira o codigo de 6 digitos.' });
      return;
    }
    if (roomCount(code) >= MAX_PLAYERS_PER_ROOM) {
      sendJson(client, { type: 'error', message: 'Sala cheia.' });
      return;
    }
    const count = joinRoom(client, code);
    sendJson(client, { type: 'welcome', room: code, onlineCount: count });
    return;
  }

  if (!client.room) return;

  if (msg.type === 'ping') {
    sendJson(client, { type: 'pong', ts: msg.ts || 0, onlineCount: roomCount(client.room) });
    return;
  }

  if (VOICE_TYPES.has(msg.type)) {
    // Sinalizacao WebRTC direcionada: so entrega para o peer "to" se ele
    // estiver na MESMA sala; "from" e sempre o id real de quem enviou
    // (cliente nao consegue se passar por outro). Sem "to" valido, descarta.
    if (text.length > MAX_VOICE_MESSAGE_BYTES) return;
    const to = String(msg.to || '').slice(0, 64);
    if (!to || to === client.id) return;
    const set = rooms.get(client.room);
    if (!set) return;
    for (const other of set) {
      if (other !== client && other.id === to) {
        const out = Object.assign({}, msg, { from: client.id, to });
        sendJson(other, out);
        return;
      }
    }
    return;
  }

  if (msg.type === 'state') {
    // Arbitragem de banco (2.6): cliente antigo nao manda veh/seat e
    // passa direto; cliente novo reivindicando banco ocupado recebe
    // seat_denied e troca de banco/desce (ver GameSimulation).
    const veh = typeof msg.veh === 'string' ? msg.veh.slice(0, 80) : '';
    const seat = Number.isInteger(msg.seat) ? msg.seat : -1;
    if (veh && seat >= 0 && seat <= 5) {
      let claims = seatClaims.get(client.room);
      if (!claims) {
        claims = new Map();
        seatClaims.set(client.room, claims);
      }
      const key = veh + ':' + seat;
      const now = Date.now();
      const existing = claims.get(key);
      if (existing && existing.client !== client && now - existing.ts < SEAT_CLAIM_TTL_MS) {
        sendJson(client, { type: 'seat_denied', veh, seat });
        return;
      }
      for (const [otherKey, claim] of claims) {
        if (claim.client === client && otherKey !== key) claims.delete(otherKey);
      }
      claims.set(key, { client, ts: now });
    } else {
      releaseSeatClaims(client);
    }
  }

  if (msg.type === 'state' || msg.type === 'chat' || msg.type === 'horn') {
    // Repassa como veio (o cliente ja manda id/username/posicao), so para a sala.
    const set = rooms.get(client.room);
    if (!set) return;
    const payload = Buffer.from(text, 'utf8');
    for (const other of set) {
      if (other !== client) sendFrame(other.socket, 0x1, payload);
    }
  }
}

// ---------------------------------------------------------------------------
// WebSocket (RFC 6455) minimo: handshake, frames de texto, ping/pong, close.
// ---------------------------------------------------------------------------

function sendFrame(socket, opcode, payload) {
  if (socket.destroyed) return;
  const len = payload.length;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  header[0] = 0x80 | opcode;
  try {
    socket.write(Buffer.concat([header, payload]));
  } catch (_) {
    socket.destroy();
  }
}

function attachWebSocket(socket) {
  const client = { socket, id: '', username: 'Jogador', room: null, alive: true };
  let buffer = Buffer.alloc(0);
  let fragments = [];

  socket.on('data', (chunk) => {
    buffer = Buffer.concat([buffer, chunk]);
    if (buffer.length > MAX_MESSAGE_BYTES * 4) {
      socket.destroy();
      return;
    }
    while (true) {
      if (buffer.length < 2) return;
      const fin = (buffer[0] & 0x80) !== 0;
      const opcode = buffer[0] & 0x0f;
      const masked = (buffer[1] & 0x80) !== 0;
      let len = buffer[1] & 0x7f;
      let offset = 2;
      if (len === 126) {
        if (buffer.length < offset + 2) return;
        len = buffer.readUInt16BE(offset);
        offset += 2;
      } else if (len === 127) {
        if (buffer.length < offset + 8) return;
        const big = buffer.readBigUInt64BE(offset);
        if (big > BigInt(MAX_MESSAGE_BYTES)) {
          socket.destroy();
          return;
        }
        len = Number(big);
        offset += 8;
      }
      let mask = null;
      if (masked) {
        if (buffer.length < offset + 4) return;
        mask = buffer.subarray(offset, offset + 4);
        offset += 4;
      }
      if (buffer.length < offset + len) return;
      let payload = buffer.subarray(offset, offset + len);
      buffer = buffer.subarray(offset + len);
      if (mask) {
        payload = Buffer.from(payload);
        for (let i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
      }

      if (opcode === 0x8) {
        sendFrame(socket, 0x8, Buffer.alloc(0));
        socket.end();
        return;
      }
      if (opcode === 0x9) {
        sendFrame(socket, 0xa, payload);
        continue;
      }
      if (opcode === 0xa) {
        client.alive = true;
        continue;
      }
      if (opcode === 0x1 || opcode === 0x0) {
        fragments.push(payload);
        if (fin) {
          const full = Buffer.concat(fragments);
          fragments = [];
          if (full.length <= MAX_MESSAGE_BYTES) {
            handleMessage(client, full.toString('utf8'));
          }
        }
      }
    }
  });

  const cleanup = () => leaveRoom(client);
  socket.on('close', cleanup);
  socket.on('error', cleanup);
  socket.setNoDelay(true);
  return client;
}

const clients = new Set();

const server = http.createServer((req, res) => {
  if (req.url === '/healthz' || req.url === '/') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: true, service: 'redgov-online', rooms: rooms.size }));
    return;
  }
  res.writeHead(404, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ ok: false }));
});

server.on('upgrade', (req, socket) => {
  const key = req.headers['sec-websocket-key'];
  if (!key) {
    socket.destroy();
    return;
  }
  const accept = crypto
    .createHash('sha1')
    .update(key + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11')
    .digest('base64');
  socket.write(
    'HTTP/1.1 101 Switching Protocols\r\n' +
      'Upgrade: websocket\r\n' +
      'Connection: Upgrade\r\n' +
      `Sec-WebSocket-Accept: ${accept}\r\n\r\n`
  );
  const client = attachWebSocket(socket);
  clients.add(client);
  socket.on('close', () => clients.delete(client));
});

// Heartbeat: derruba conexao morta para a sala nao ficar com fantasma.
setInterval(() => {
  for (const client of clients) {
    if (!client.alive) {
      client.socket.destroy();
      continue;
    }
    client.alive = false;
    sendFrame(client.socket, 0x9, Buffer.alloc(0));
  }
}, 30000).unref();

server.listen(PORT, () => {
  console.log(`redgov-online ouvindo na porta ${PORT}`);
});
