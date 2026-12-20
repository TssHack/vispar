// Exercise the real sandboxed preload, libmpv and the canvas on the same origin as the app.
const { app, BrowserWindow, protocol, sharedTexture } = require('electron');
const path = require('node:path');
const { registerMpv } = require('../../desktop/mpv');

protocol.registerSchemesAsPrivileged([
  { scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } },
]);

function testPlayback() {
  const canvas = document.querySelector('canvas');
  let seekRequested = false;
  const send = window.visparMpv.open('https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4', event => {
    if (event.type === 'failed' || (event.type === 'end-file' && event.reason === 'error')) {
      console.error('Playback failed');
    }
    if (event.type === 'file-loaded') {
      send('mute', 1);
      send('pause', 0);
    }
    if (event.name !== 'time-pos' || !Number.isFinite(event.value)) return;
    if (event.value > 0.25 && !seekRequested) {
      seekRequested = true;
      send('seek', 1.8);
    } else if (seekRequested && event.value >= 1.8 && canvas.width > 300) {
      const pixels = canvas.getContext('2d').getImageData(canvas.width / 2, canvas.height / 2, 16, 16).data;
      if (pixels.some((v, i) => i % 4 !== 3 && v > 15)) {
        send('pause', 1);
        send('close', 0);
        console.log('Frame received after seek');
      }
    }
  });
}

app.whenReady().then(async () => {
  const html = `<canvas data-vispar-mpv></canvas><script>(${testPlayback})();</script>`;
  protocol.handle('app', () => new Response(html, { headers: { 'Content-Type': 'text/html' } }));
  const win = new BrowserWindow({
    show: false,
    webPreferences: {
      preload: path.resolve(__dirname, '../../desktop/preload.js'),
      backgroundThrottling: false, contextIsolation: true, sandbox: true,
    },
  });
  win.webContents.on('console-message', ({ message, level }) => {
    console.log(message);
    if (message === 'Frame received after seek') setTimeout(() => app.quit(), 500);
    if (level === 'error') app.exit(1);
  });
  win.webContents.on('render-process-gone', () => app.exit(1));
  registerMpv(win, sharedTexture);
  setTimeout(() => app.exit(1), 45000);
  await win.loadURL('app://vispar/');
}).catch(error => {
  console.error(error);
  app.exit(1);
});
