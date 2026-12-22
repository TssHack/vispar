import { faNum } from './format';

export function timeAgo(ms: number): string {
  const m = Math.round(ms / 60000);
  if (m < 1) return 'همین الان';
  if (m < 60) return `${faNum(m)} دقیقه پیش`;
  const h = Math.round(m / 60);
  if (h < 24) return `${faNum(h)} ساعت پیش`;
  return `${faNum(Math.round(h / 24))} روز پیش`;
}
