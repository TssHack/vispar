import type { GithubRelease } from '@/api/types';
import { compareVersions, findUpdate, parseVersion, pickAsset, type ReleaseTarget } from '@/update/version';
import type { LinuxPackage } from '@/update/linuxPackage';

export type NoticePlatform = ReleaseTarget | 'tv' | 'web';

/** A message the owner sent from the server. */
export type Notice = {
  id: string;
  title: string;
  body: string;
  /** A page of the app (`/movie/12`) or an https address. */
  url: string | null;
  button: string | null;
  notify: boolean;
  platforms: string[] | null;
  minVersion: string | null;
  maxVersion: string | null;
  startsAt: number;
  endsAt: number | null;
};

/** An update sent from the server. Older versions cannot put a `required` one off. */
export type ServerRelease = GithubRelease & { required: boolean };

export type Feed = { notices: Notice[]; releases: ServerRelease[] };

export const EMPTY_FEED: Feed = { notices: [], releases: [] };

const isObj = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v);
const text = (v: unknown): string => (typeof v === 'string' ? v.trim() : '');
const list = <T>(v: unknown, parse: (o: Record<string, unknown>) => T | null): T[] => (Array.isArray(v) ? v.filter(isObj).map(parse).filter((x): x is T => x !== null) : []);

/** `//host` and `/\host` are other sites written like a page of the app. */
export const isAppPage = (url: string): boolean => /^\/(?![/\\])/.test(url);
const isHttps = (url: string): boolean => /^https:\/\/[^\s/@\\]+(\/|$|[?#])/i.test(url);

function parseNotice(o: Record<string, unknown>): Notice | null {
  const [id, title, body, url] = [text(o.id), text(o.title), text(o.body), text(o.url)];
  const startsAt = Date.parse(text(o.startsAt));
  if (!id || !title || !body || Number.isNaN(startsAt)) return null;
  // An unknown limit means the message is not meant for this app as it is: leave it out rather than show it to everyone.
  const endsAt = o.endsAt === undefined ? null : Date.parse(text(o.endsAt));
  const versions = [o.minVersion, o.maxVersion].map((v) => (v === undefined ? null : text(v)));
  if ((endsAt !== null && Number.isNaN(endsAt)) || versions.some((v) => v !== null && !parseVersion(v))) return null;
  if (o.platforms !== undefined && !Array.isArray(o.platforms)) return null;
  const opens = isAppPage(url) || isHttps(url) ? url : null;
  return {
    id,
    title,
    body,
    url: opens,
    button: opens ? text(o.button) || null : null,
    notify: o.notify === true,
    platforms: Array.isArray(o.platforms) ? o.platforms.map(text) : null,
    minVersion: versions[0]!,
    maxVersion: versions[1]!,
    startsAt,
    endsAt,
  };
}

function parseServerRelease(o: Record<string, unknown>): ServerRelease | null {
  const version = text(o.version);
  if (!parseVersion(version)) return null;
  const assets = list(o.files, (f) => {
    const [name, url] = [text(f.name), text(f.url)];
    return name && isHttps(url) ? { name, url, size: typeof f.size === 'number' ? f.size : 0 } : null;
  });
  if (!assets.length) return null;
  return {
    tagName: `v${version}`,
    name: `v${version}`,
    body: text(o.notes),
    htmlUrl: '',
    publishedAt: text(o.publishedAt),
    prerelease: false,
    draft: false,
    assets,
    apkUrl: null,
    apkSize: null,
    required: o.required === true,
  };
}

/** Never throws: what cannot be read is left out. */
export function parseFeed(json: unknown): Feed {
  if (!isObj(json)) return EMPTY_FEED;
  return { notices: list(json.notices, parseNotice), releases: list(json.releases, parseServerRelease) };
}

/** The messages for this device, newest first. */
export function noticesFor(notices: Notice[], device: { platform: NoticePlatform; version: string; now: number }): Notice[] {
  const { platform, version, now } = device;
  return notices
    .filter(
      (n) =>
        n.startsAt <= now &&
        (n.endsAt === null || n.endsAt > now) &&
        (!n.platforms || n.platforms.includes(platform)) &&
        (!n.minVersion || compareVersions(version, n.minVersion) >= 0) &&
        (!n.maxVersion || compareVersions(version, n.maxVersion) <= 0),
    )
    .sort((a, b) => b.startsAt - a.startsAt);
}

/** Names the server's updates for this version, to tell a change from the same answer read again. */
export const newerReleases = (server: ServerRelease[], version: string): string =>
  server
    .filter((r) => compareVersions(r.tagName, version) > 0)
    .map((r) => `${r.tagName}${r.required ? '!' : ''}`)
    .sort()
    .join(' ');

export type OfferedUpdate = { release: GithubRelease; required: boolean };

/**
 * The newest update of both sources. An update from the server counts only on devices it has a file for,
 * so it can be meant for one platform, and wins over GitHub's entry for the same version. The offer is
 * required when any newer one from the server is, but never without a file: nobody is locked out of an
 * app that they cannot update.
 */
export function offerUpdate(
  github: GithubRelease[],
  server: ServerRelease[],
  device: { version: string; target: ReleaseTarget | null; tv: boolean; linuxPackage: LinuxPackage | null },
): OfferedUpdate | null {
  const { target } = device;
  const hasFile = (r: GithubRelease) => target !== null && pickAsset(r, target, device) !== null;
  const sent = server.filter(hasFile);
  const own = new Set(sent.map((r) => parseVersion(r.tagName)!.join('.')));
  const release = findUpdate([...sent, ...github.filter((r) => !own.has((parseVersion(r.tagName) ?? []).join('.')))], device.version);
  if (!release) return null;
  const wanted = sent.some((r) => r.required && compareVersions(r.tagName, device.version) > 0);
  return { release, required: wanted && hasFile(release) };
}
