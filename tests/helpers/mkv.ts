/** A tiny Matroska writer, enough to build the shapes real files have. */
const vsize = (n: number): number[] => {
  // 8-byte size, as mkvmerge writes for Segment and Cluster; small elements use 1-4 bytes below.
  if (n < 0x7f) return [0x80 | n];
  if (n < 0x3fff) return [0x40 | (n >> 8), n & 0xff];
  if (n < 0x1fffff) return [0x20 | (n >> 16), (n >> 8) & 0xff, n & 0xff];
  return [0x10 | (n >> 24), (n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff];
};
const idBytes = (id: number): number[] => {
  const out: number[] = [];
  for (let v = id; v > 0; v = Math.floor(v / 256)) out.unshift(v & 0xff);
  return out;
};
export const el = (id: number, ...body: (number[] | Uint8Array)[]): number[] => {
  const data = body.flatMap((b) => Array.from(b));
  return [...idBytes(id), ...vsize(data.length), ...data];
};
export const u = (id: number, v: number) => {
  const b: number[] = [];
  for (let x = v; x > 0 || b.length === 0; x = Math.floor(x / 256)) b.unshift(x & 0xff);
  return el(id, b);
};
export const s = (id: number, v: string) => el(id, Array.from(new TextEncoder().encode(v)));
const fixed8 = (id: number, v: number) => {
  const b = new Array(8).fill(0);
  for (let i = 7, x = v; i >= 0; i--, x = Math.floor(x / 256)) b[i] = x & 0xff;
  return el(id, b);
};

export type Line = { time: number; text: string | Uint8Array; duration?: number; group?: boolean };

/**
 * Builds: EBML header, Segment { SeekHead, Info, Tracks, Cluster(s), Cues }. Cluster sizes use 8
 * bytes like mkvmerge. Returns the file and its cue offsets for assertions.
 */
export function buildMkv(opts: { lines: Line[]; codec?: string; language?: string; name?: string; cueSubtitles?: boolean; extraTrack?: number[] }) {
  const { lines, codec = 'S_TEXT/UTF8', language = 'per', name, cueSubtitles = true } = opts;
  const header = el(0x1a45dfa3, u(0x4282, 0), s(0x4282, 'matroska'));
  const info = el(0x1549a966, u(0x2ad7b1, 1_000_000));
  const subTrack = el(0xae, u(0xd7, 3), u(0x83, 0x11), s(0x86, codec), s(0x22b59c, language), ...(name ? [s(0x536e, name)] : []), u(0x88, 1));
  const videoTrack = el(0xae, u(0xd7, 1), u(0x83, 1), s(0x86, 'V_MPEG4/ISO/AVC'));
  const tracks = el(0x1654ae6b, videoTrack, subTrack, ...(opts.extraTrack ? [opts.extraTrack] : []));

  // Clusters: one per line, with a video block in front so the relative position is not 0.
  const clusters: number[][] = [];
  const cuePoints: { time: number; cluster: number; relative: number; duration?: number }[] = [];
  const seekHeadSize = 3 * 20; // reserved below with a Void element
  const before = (): number => seekHeadSize + info.length + tracks.length + clusters.reduce((n, c) => n + c.length, 0);
  for (const line of lines) {
    const payload = typeof line.text === 'string' ? Array.from(new TextEncoder().encode(line.text)) : Array.from(line.text);
    const video = el(0xa3, [0x81, 0, 0, 0x80], new Array(300).fill(7));
    const block = [0x83, 0, 0, 0x80, ...payload]; // track 3, timecode 0, keyframe
    const sub = line.group ? el(0xa0, el(0xa1, block), u(0x9b, line.duration ?? 1000)) : el(0xa3, block);
    const data = [...u(0xe7, line.time), ...video, ...sub];
    const relative = u(0xe7, line.time).length + video.length;
    const cluster = [0x1f, 0x43, 0xb6, 0x75, 0x01, 0, 0, 0, 0, 0, (data.length >> 8) & 0xff, data.length & 0xff, ...data];
    cuePoints.push({ time: line.time, cluster: before(), relative, duration: line.group ? undefined : line.duration });
    clusters.push(cluster);
  }
  const cues = el(
    0x1c53bb6b,
    ...cuePoints.map((p) =>
      el(0xbb, u(0xb3, p.time), el(0xb7, u(0xf7, cueSubtitles ? 3 : 1), u(0xf1, p.cluster), u(0xf0, p.relative), ...(p.duration ? [u(0xb2, p.duration)] : []))),
    ),
  );
  const cuesPos = before();
  const seekHead = el(0x114d9b74, el(0x4dbb, el(0x53ab, idBytes(0x1c53bb6b)), fixed8(0x53ac, cuesPos)));
  const pad = el(0xec, new Array(seekHeadSize - seekHead.length - 2).fill(0));
  const body = [...seekHead, ...pad, ...info, ...tracks, ...clusters.flat(), ...cues];
  const segment = [0x18, 0x53, 0x80, 0x67, 0x01, 0, 0, 0, (body.length >> 24) & 0xff, (body.length >> 16) & 0xff, (body.length >> 8) & 0xff, body.length & 0xff, ...body];
  return new Uint8Array([...header, ...segment]);
}
