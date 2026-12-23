import type { GithubRelease, ReleaseAsset } from '@/api/types';

import { LINUX_EXT, type LinuxPackage } from './linuxPackage';

export type ReleaseTarget = 'android' | 'ios' | 'windows' | 'mac' | 'linux';

/** "v2.1.0", "2.1", "release-2.1.0-beta" → [2, 1, 0]. Returns null when no number is found. */
export function parseVersion(input: string | null | undefined): number[] | null {
  if (!input) return null;
  const m = String(input).match(/(\d+)(?:\.(\d+))?(?:\.(\d+))?/);
  if (!m) return null;
  return [Number(m[1]), Number(m[2] ?? 0), Number(m[3] ?? 0)];
}

/** Negative if a < b, 0 if equal, positive if a > b. Unparseable versions sort lowest. */
export function compareVersions(a: string | null | undefined, b: string | null | undefined): number {
  const pa = parseVersion(a);
  const pb = parseVersion(b);
  if (!pa && !pb) return 0;
  if (!pa) return -1;
  if (!pb) return 1;
  for (let i = 0; i < 3; i++) {
    if (pa[i] !== pb[i]) return pa[i] - pb[i];
  }
  return 0;
}

/** Newest published, non-draft, non-prerelease release that is newer than `current`. */
export function findUpdate(releases: GithubRelease[], current: string, opts: { includePrerelease?: boolean } = {}) {
  const eligible = releases
    .filter((r) => !r.draft && (opts.includePrerelease || !r.prerelease) && parseVersion(r.tagName))
    .sort((x, y) => compareVersions(y.tagName, x.tagName));
  const latest = eligible[0];
  if (!latest) return null;
  return compareVersions(latest.tagName, current) > 0 ? latest : null;
}

/**
 * Whether a release has a file made for this device. `pickAsset` settles for the next best one (a TV APK on
 * a phone, a .deb on an rpm system), which is a help on a release page and wrong for an update that was sent
 * to some devices only. One APK is for phones and TVs, unless its name says "tv" or "phone".
 */
export function hasOwnFile(release: Pick<GithubRelease, 'assets'>, target: ReleaseTarget, opts: { tv?: boolean; linuxPackage?: LinuxPackage | null } = {}): boolean {
  const name = pickAsset(release, target, opts)?.name.toLowerCase();
  if (!name) return false;
  if (target === 'android') return opts.tv ? /tv/.test(name) || !/phone/.test(name) : !/tv/.test(name);
  if (target === 'linux') return name.endsWith(LINUX_EXT[opts.linuxPackage ?? 'appimage'].toLowerCase());
  return true;
}

/**
 * Picks the installer for a platform out of a release's files (Windows prefers the setup over the
 * portable build). On Linux, `linuxPackage` is how this copy was installed: a deb/rpm/pacman install
 * gets the same format, so the package manager keeps tracking it. When it is unknown, or the release
 * has no file of that format, the AppImage (runs on any distribution) and then the .deb.
 */
export function pickAsset(
  release: Pick<GithubRelease, 'assets'>,
  target: ReleaseTarget,
  opts: { tv?: boolean; linuxPackage?: LinuxPackage | null } = {},
): ReleaseAsset | null {
  const has = (a: ReleaseAsset, ...ext: string[]) => ext.some((e) => a.name.toLowerCase().endsWith(e));
  const list = release.assets;
  switch (target) {
    case 'android':
      // Phones and TVs get separate APKs (the TV one has "tv" in its name).
      // The universal APK is the one to update from; the x86_64-only builds are for emulators.
      return (
        list.find((a) => has(a, '.apk') && !/x86/i.test(a.name) && /tv/i.test(a.name) === !!opts.tv) ??
        list.find((a) => has(a, '.apk') && !/x86/i.test(a.name)) ??
        null
      );
    case 'ios':
      // The device build; the Simulator zip cannot be installed on an iPhone.
      return list.find((a) => has(a, '.ipa')) ?? null;
    case 'windows':
      return list.find((a) => has(a, '.exe') && !/portable/i.test(a.name)) ?? list.find((a) => has(a, '.exe')) ?? null;
    case 'mac':
      return list.find((a) => has(a, '.dmg')) ?? list.find((a) => has(a, '.zip') && /mac|darwin/i.test(a.name)) ?? null;
    case 'linux':
      return (
        (opts.linuxPackage ? list.find((a) => has(a, LINUX_EXT[opts.linuxPackage!])) : undefined) ??
        list.find((a) => has(a, '.appimage')) ??
        list.find((a) => has(a, '.deb')) ??
        null
      );
  }
}
