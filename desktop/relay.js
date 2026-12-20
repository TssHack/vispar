'use strict';
const { mediaUrl } = require('./mpv');

/**
 * The media files are served over plain HTTP, which an app:// page may not load directly. This relays
 * them (with Range support, so seeking works) from the user's own machine. Only http(s) URLs are
 * accepted, and local/private addresses are refused so the relay cannot be pointed at the network:
 * the same rule as for mpv. `fetch` is Electron's `net.fetch`.
 */
async function relayMedia(fetch, request, target) {
  const allowed = mediaUrl(target);
  if (!allowed) return new Response('Forbidden', { status: 403 });
  const url = new URL(allowed);
  const headers = {};
  const range = request.headers.get('range');
  if (range) headers.Range = range;
  try {
    const upstream = await fetch(url.toString(), { headers, redirect: 'follow' });
    const out = new Headers();
    for (const h of ['content-length', 'content-range', 'accept-ranges', 'last-modified', 'etag']) {
      const v = upstream.headers.get(h);
      if (v) out.set(h, v);
    }
    let type = upstream.headers.get('content-type') || '';
    // Chromium plays H.264/AAC inside Matroska when it is labelled as WebM.
    if (/\.mkv(\?|$)/i.test(url.pathname) || /matroska/i.test(type)) type = 'video/webm';
    else if (!type || /octet-stream/i.test(type)) type = /\.mp4(\?|$)/i.test(url.pathname) ? 'video/mp4' : type || 'video/mp4';
    out.set('content-type', type);
    if (!out.has('accept-ranges')) out.set('accept-ranges', 'bytes');
    return new Response(upstream.body, { status: upstream.status, headers: out });
  } catch {
    return new Response('Upstream unreachable', { status: 502 });
  }
}

module.exports = { relayMedia };
