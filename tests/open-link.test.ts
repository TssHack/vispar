import { beforeEach, describe, expect, it, vi } from 'vitest';

const mock = vi.hoisted(() => ({ openURL: vi.fn(), toast: vi.fn() }));
vi.mock('react-native', () => ({ Linking: { openURL: mock.openURL } }));
vi.mock('@/components/Toast', () => ({ toast: mock.toast }));

import { openLink } from '@/lib/openLink';

describe('opening a web address', () => {
  beforeEach(() => {
    mock.openURL.mockReset();
    mock.toast.mockReset();
  });

  it('says nothing when a browser takes it', async () => {
    mock.openURL.mockResolvedValue(true);
    expect(await openLink('https://ehsanfazli.ir')).toBe(true);
    expect(mock.toast).not.toHaveBeenCalled();
  });

  it('shows the address when no app can open it, however the platform says so', async () => {
    for (const fail of [() => Promise.reject(new Error('No Activity found to handle Intent')), () => { throw new Error('Invalid URL'); }]) {
      mock.toast.mockReset();
      mock.openURL.mockImplementation(fail);
      expect(await openLink('https://github.com/tsshack/vispar/releases/latest')).toBe(false);
      expect(mock.toast).toHaveBeenCalledTimes(1);
      expect(mock.toast.mock.calls[0]![0]).toContain('\ngithub.com/tsshack/vispar/releases/latest');
    }
  });
});
