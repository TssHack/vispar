// Usage: node e2e/ios/status-bar.cjs <screenshot.bmp>
// Fails unless the status bar strip is light with dark text on it (#94). The workflow converts the
// Simulator's screenshot to BMP with sips, so no image library is needed.
const { readFileSync } = require('node:fs');

/** Height of the strip read, in pixels at 2x: the clock sits inside the first 24 points. */
const STRIP = 48;

/** Brightness (0-255) of every pixel in the top `rows` rows of an uncompressed 24 or 32 bit BMP. */
function topRows(bmp, rows) {
  if (bmp.toString('latin1', 0, 2) !== 'BM') throw new Error('not a BMP file');
  const start = bmp.readUInt32LE(10);
  const width = bmp.readInt32LE(18);
  const height = bmp.readInt32LE(22);
  const bytes = bmp.readUInt16LE(28) / 8;
  if (bytes !== 3 && bytes !== 4) throw new Error(`unexpected depth: ${bytes * 8} bit`);
  const stride = Math.ceil((width * bytes) / 4) * 4;
  const out = [];
  for (let y = 0; y < Math.min(rows, Math.abs(height)); y++) {
    // A positive height means the rows are stored from the bottom up.
    const row = start + (height > 0 ? height - 1 - y : y) * stride;
    for (let x = 0; x < width; x++) {
      const i = row + x * bytes;
      out.push(0.114 * bmp[i] + 0.587 * bmp[i + 1] + 0.299 * bmp[i + 2]);
    }
  }
  return out;
}

function check(bmp) {
  const values = topRows(bmp, STRIP).sort((a, b) => a - b);
  const background = values[Math.floor(values.length / 2)];
  const dark = values.filter((v) => v < 90).length;
  return { background: Math.round(background), dark, ok: background > 200 && dark >= 50 };
}

module.exports = { check };

if (require.main === module) {
  const result = check(readFileSync(process.argv[2]));
  console.log(`status bar: background ${result.background}, ${result.dark} dark pixels`);
  if (!result.ok) {
    console.error('The status bar is not dark text on a light page.');
    process.exit(1);
  }
}
