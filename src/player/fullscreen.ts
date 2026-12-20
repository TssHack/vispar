type Page = { requestFullscreen?: () => Promise<void> };
type Video = Partial<HTMLVideoElement> & { webkitEnterFullscreen?: () => void };

/**
 * Fills the screen with the page, or with the video alone where only videos may do that (Safari on
 * iPhone, which then shows its own controls). Returns false when the browser offers neither.
 */
export function enterFullscreen(page: Page, video: Video | null): boolean {
  if (page.requestFullscreen) {
    page.requestFullscreen().catch(() => {});
    return true;
  }
  if (!video?.webkitEnterFullscreen) return false;
  try {
    video.webkitEnterFullscreen();
  } catch {
    // Refused until the video has loaded; the button can be pressed again.
  }
  return true;
}
