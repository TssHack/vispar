/**
 * The image to load, if any. A failure belongs to the address that failed: the home slider shows its
 * slides in one view, and a broken cover must not hide the covers after it.
 */
export const imageToShow = (uri: string | undefined, failedUri: string | null): string | null => (uri && uri !== failedUri ? uri : null);
