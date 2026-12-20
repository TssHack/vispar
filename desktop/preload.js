'use strict';
const { contextBridge, ipcRenderer, sharedTexture } = require('electron');
let active;
let sequence = 0;
function canvasFor(id, width, height) {
  if (id !== active?.id) return;
  const canvas = document.querySelector('canvas[data-vispar-mpv]');
  if (!canvas) return;
  if (canvas.width !== width || canvas.height !== height) {
    canvas.width = width;
    canvas.height = height;
  }
  return canvas.getContext('2d', { alpha: false });
}
if (sharedTexture) {
  sharedTexture.setSharedTextureReceiver(async ({ importedSharedTexture: texture }, id) => {
    let frame;
    try {
      if (active?.id !== id) return;
      frame = texture.getVideoFrame();
      canvasFor(id, frame.displayWidth, frame.displayHeight)?.drawImage(frame, 0, 0);
    } finally {
      frame?.close();
      texture.release();
    }
  });
}
ipcRenderer.on('mpv:pixels', (_, id, width, height, bytes) => {
  try {
    const ctx = canvasFor(id, width, height);
    if (!ctx) return;
    const pixels = new Uint8ClampedArray(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    // libmpv software output is rgb0, with unused alpha. Width is a multiple of 16.
    for (let i = 3; i < pixels.length; i += 4) pixels[i] = 255;
    ctx.putImageData(new ImageData(pixels, width, height), 0, 0);
  } finally { ipcRenderer.send('mpv:control', id, 'drawn'); }
});
ipcRenderer.on('mpv:event', (_, id, event) => {
  if (active?.id === id) active.receive(event);
});
contextBridge.exposeInMainWorld('visparMpv', {
  open(url, receive) {
    const id = ++sequence;
    active = { id, receive };
    const failed = () => { if (active?.id === id) receive({ type: 'failed' }); };
    ipcRenderer.invoke('mpv:open', id, url, !!sharedTexture).then(ok => { if (!ok) failed(); }, failed);
    return (key, value) => {
      if (active?.id !== id) return;
      if (key === 'close') active = undefined;
      ipcRenderer.send('mpv:control', id, key, value);
    };
  },
});
const setTheme = choice => ipcRenderer.send('theme', choice);
contextBridge.exposeInMainWorld('visparShell', { setTheme });
// The saved choice, before the page paints: the window must not flash in the other theme.
setTheme(localStorage.getItem('vispar.theme'));
