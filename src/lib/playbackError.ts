/** Plain functions only (no React Native imports) so they can be unit tested. */

export type PlaybackHint = { title: string; body: string };

const WEB_MEDIA_ERROR_NAMES: Record<number, string> = {
  1: 'MEDIA_ERR_ABORTED',
  2: 'MEDIA_ERR_NETWORK',
  3: 'MEDIA_ERR_DECODE',
  4: 'MEDIA_ERR_SRC_NOT_SUPPORTED',
};

/** Formats an HTMLMediaElement MediaError into a readable message even when `error.message` is empty. */
export function describeWebMediaError(err: { code?: number; message?: string } | null | undefined): string | null {
  if (!err) return null;
  const name = typeof err.code === 'number' ? WEB_MEDIA_ERROR_NAMES[err.code] : undefined;
  const msg = err.message?.trim();
  if (name && msg) return msg.includes(name) ? msg : `${name}: ${msg}`;
  if (name) return name;
  if (msg) return msg;
  return typeof err.code === 'number' ? `MEDIA_ERR_${err.code}` : 'Unknown player error';
}

/** Turns a raw player error into something a person can act on. The raw text is still shown below it. */
export function explainPlaybackError(message: string | undefined | null): PlaybackHint {
  const m = (message ?? '').toLowerCase();
  if (m.includes('cleartext')) return { title: 'اتصال HTTP مسدود است', body: 'این نسخه‌ی برنامه اجازه‌ی اتصال HTTP را ندارد. آخرین نسخه را نصب کنید.' };
  if (/timeout|timed out|unable to connect|unknownhost|unresolved|connect|network/.test(m)) return { title: 'به سرور فایل نرسیدیم', body: 'سرور فایل جواب نمی‌دهد یا از شبکه‌ی شما در دسترس نیست (فیلترینگ، VPN یا قطعی). اینترنت و VPN را بررسی کنید یا کیفیت دیگری را امتحان کنید.' };
  if (/response code: 40[13]|403|401/.test(m)) return { title: 'سرور اجازه‌ی دسترسی نداد', body: 'سرور فایل این درخواست را رد کرد. با پلیر دیگر یا دانلودر امتحان کنید.' };
  if (/response code: 404|404|response code: 410/.test(m)) return { title: 'فایل روی سرور پیدا نشد', body: 'لینک این کیفیت دیگر معتبر نیست. کیفیت دیگری را امتحان کنید.' };
  if (/decoder|decode|codec|format|unsupported|not_supported|not supported|demuxer|exceeds/.test(m)) return { title: 'قالب یا کدک پشتیبانی نمی‌شود', body: 'دستگاه نمی‌تواند این کدک (مثلاً HEVC یا DTS) را پخش کند. با VLC یا MX Player پخش کنید.' };
  return { title: 'پخش این فایل ممکن نشد', body: 'اینترنت و VPN را بررسی کنید، کیفیت دیگری را امتحان کنید یا با پلیر دیگر پخش کنید.' };
}
