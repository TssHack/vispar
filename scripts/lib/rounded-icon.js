// Rounded app icons, drawn from assets/brand/logo-icon.svg as vectors so every size stays sharp.
//
// Where the operating system does not round the icon itself (Windows, macOS, Linux, the desktop
// window, installed PWAs, the favicon, Android 7), the icon is a rounded square ("squircle") on a
// transparent canvas. iOS, Android 8+ adaptive icons and maskable PWA icons are rounded by the
// system, so they stay full squares (iOS does not accept transparent corners).
const fs = require('node:fs');
const path = require('node:path');

const LOGO = fs.readFileSync(path.join(__dirname, '..', '..', 'assets', 'brand', 'logo-icon.svg'), 'utf8');
/** The logo's drawing (viewBox 0 0 100 100) without the outer <svg> element. */
const ART = LOGO.replace(/<\/?svg[^>]*>/g, '');

/**
 * A superellipse |x|^n + |y|^n = 1 scaled to a box: the continuous-corner "squircle" Apple uses,
 * which reads rounder than a rectangle with circular corners. n = 5 is close to Apple's shape.
 */
function squirclePath(x, y, size, n = 5, steps = 360) {
  const r = size / 2;
  const cx = x + r;
  const cy = y + r;
  const pts = [];
  for (let i = 0; i < steps; i++) {
    const t = (i / steps) * 2 * Math.PI;
    const c = Math.cos(t);
    const s = Math.sin(t);
    pts.push(
      `${(cx + r * Math.sign(c) * Math.abs(c) ** (2 / n)).toFixed(3)},${(cy + r * Math.sign(s) * Math.abs(s) ** (2 / n)).toFixed(3)}`,
    );
  }
  return `M${pts.join('L')}Z`;
}

/**
 * The icon as a rounded square filling `size` up to a small margin (`margin`, a fraction of the
 * size), for Windows, Linux, the window icon, PWAs and the favicon. Android 7 uses margin 0: Expo
 * also cuts its round launcher icon from the same file, and a full-size squircle contains that
 * whole circle, so the round icon has no edge showing.
 */
function roundedIconSvg(size, margin = 0.04) {
  const inset = size * margin;
  const body = size - 2 * inset;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}">
  <defs><clipPath id="shape"><path d="${squirclePath(inset, inset, body)}"/></clipPath></defs>
  <g clip-path="url(#shape)"><g transform="translate(${inset},${inset}) scale(${body / 100})">${ART}</g></g>
</svg>`;
}

/**
 * The icon on Apple's macOS grid: an 824 px squircle centred on a 1024 px transparent canvas, with
 * a soft shadow under it. macOS does not round app icons; since macOS 26 an icon that does not fit
 * this shape is shrunk into a grey box.
 */
function macIconSvg(size = 1024) {
  const k = size / 1024;
  const body = 824 * k;
  const off = 100 * k;
  const shape = squirclePath(off, off, body);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}">
  <defs>
    <clipPath id="shape"><path d="${shape}"/></clipPath>
    <filter id="shadow" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="${14 * k}"/></filter>
  </defs>
  <path d="${shape}" transform="translate(0,${12 * k})" fill="#000" fill-opacity="0.3" filter="url(#shadow)"/>
  <g clip-path="url(#shape)"><g transform="translate(${off},${off}) scale(${body / 100})">${ART}</g></g>
</svg>`;
}

module.exports = { roundedIconSvg, macIconSvg, squirclePath };
