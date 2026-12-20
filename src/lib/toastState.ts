/** What is on screen once the toast `ended` has faded out: nothing, unless a newer one took its place meanwhile. */
export const afterFade = <T extends { id: number }>(shown: T | null, ended: T): T | null => (shown?.id === ended.id ? null : shown);
