'use strict';
const path = require('node:path');
const fs = require('node:fs');
const { isIP } = require('node:net');

// No arbitrary mpv commands or filenames cross the isolated renderer boundary.
function mediaUrl(input) {
  if (typeof input !== 'string' || input.length > 16384) return null;
  try {
    const url = new URL(input);
    const host = url.hostname.replace(/\.$/, '');
    if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password) return null;
    if (host.startsWith('[') || !host.includes('.') || /\.(localhost|local|internal)$/i.test(host)) return null;
    if (isIP(host) && /^(0|10|127|169\.254|192\.168|172\.(1[6-9]|2\d|3[01]))\./.test(host)) return null;
    return url.href;
  } catch { return null; }
}

function control(player, key, value) {
  if (!Number.isFinite(value)) return;
  switch (key) {
    case 'pause': case 'mute': return player.property(key, !!value);
    case 'volume': return player.property('volume', Math.round(100 * Math.max(0, Math.min(1, value))));
    case 'speed': return player.property('speed', Math.min(3, Math.max(0.25, value)));
    case 'seek': return player.command('seek', Math.max(0, value), 'absolute+exact');
    case 'aid': case 'sid':
      if (Number.isSafeInteger(value)) return player.property(key, value < 0 ? 'no' : value);
      break;
    case 'fit':
      player.property('keepaspect', value !== 2);
      return player.property('panscan', value === 1 ? 1 : 0);
  }
}

function libraryPath() {
  const name = { win32: 'libmpv-2.dll', darwin: 'libmpv.2.dylib', linux: 'libmpv.so.2' }[process.platform];
  const bundled = process.resourcesPath && path.join(process.resourcesPath, name);
  if (bundled && fs.existsSync(bundled)) return bundled;
  if (process.platform === 'win32') return path.join(__dirname, '../.zwork/mpv', name);
  if (process.platform === 'darwin') return ['/opt/homebrew/lib', '/usr/local/lib'].map(dir => path.join(dir, name)).find(file => fs.existsSync(file)) || name;
  return name;
}

function registerMpv(win, sharedTexture, createPlayer = options => new (require('electron-libmpv'))(options)) {
  const wc = win.webContents;
  let current;
  const trusted = e => e.senderFrame === wc.mainFrame && /^app:\/\/vispar\//.test(wc.getURL());
  function close() {
    const old = current;
    current = undefined;
    if (old) {
      old.player.property('pause', true);
      // The GPU may still own a texture. Keep the native slots alive until release.
      if (!old.pending) old.player.destroy();
    }
  }
  wc.on('did-start-navigation', details => {
    if (details.isMainFrame && !details.isSameDocument) close();
  });
  wc.on('render-process-gone', close);
  wc.once('destroyed', close);
  wc.ipc.on('mpv:control', (e, id, key, value) => {
    if (!trusted(e) || !current || current.id !== id) return;
    if (key === 'close') return close();
    if (key === 'drawn') { current.busy = false; return; }
    control(current.player, key, value);
  });
  wc.ipc.handle('mpv:open', (e, id, input, gpu) => {
    const url = mediaUrl(input);
    if (!trusted(e) || !url || !Number.isSafeInteger(id)) return false;
    close();
    const session = { id, pending: 0, busy: false };
    const send = data => {
      if (current === session && !wc.isDestroyed()) wc.send('mpv:event', id, data);
    };
    try {
      const libmpvPath = libraryPath();
      const player = createPlayer({
        libmpvPath,
        onEvent(event) {
          if (current !== session || event.type === 'log-message') return;
          const { type, name, value, reason } = event;
          send({ type, name, value, reason });
        },
        onFrame(frame) {
          if (current !== session) return;
          const { width, height, slotId, generation, handle, pixelFormat, timestamp } = frame;
          const release = () => player.releaseFrame(slotId, generation);
          if (frame.kind === 'software') {
            try {
              if (!session.busy) {
                session.busy = true;
                wc.send('mpv:pixels', id, width, height, frame.buffer);
              }
            } finally { release(); }
            return;
          }
          let texture;
          session.pending++;
          const done = () => {
            release();
            if (--session.pending === 0 && current !== session) player.destroy();
          };
          const fallback = () => {
            if (current === session && !player.enableSoftwareFallback()) send({ type: 'failed' });
          };
          try {
            texture = sharedTexture.importSharedTexture({
              textureInfo: { handle, pixelFormat, timestamp, codedSize: { width, height } },
              allReferencesReleased: done,
            });
            sharedTexture.sendSharedTexture({ frame: wc.mainFrame, importedSharedTexture: texture }, id)
              .catch(fallback).finally(() => texture.release());
          } catch {
            if (texture) texture.release();
            else done();
            fallback();
          }
        },
      });
      session.player = player;
      current = session;
      const result = player.initialize({ width: 1920, height: 1080, preferGpu: !!(gpu && sharedTexture) });
      if (!result.ok) throw new Error('mpv initialization failed');
      player.property('pause', true);
      player.property('keep-open', 'yes');
      player.property('ytdl', false);
      // Older libmpv packages, including those on Linux, accept any certificate by default.
      player.property('tls-verify', true);
      if (process.platform === 'win32') {
        const roots = path.join(path.dirname(libmpvPath), 'roots.pem');
        if (fs.existsSync(roots)) player.property('tls-ca-file', roots);
      }
      for (const name of ['duration', 'time-pos', 'demuxer-cache-duration']) player.observeProperty(name, 'double');
      for (const name of ['pause', 'paused-for-cache', 'eof-reached']) player.observeProperty(name, 'flag');
      player.observeProperty('track-list', 'node');
      if (player.command('loadfile', url, 'replace') < 0) throw new Error('Load failed');
      return true;
    } catch {
      close();
      return false;
    }
  });
}
module.exports = { registerMpv, control, mediaUrl };
