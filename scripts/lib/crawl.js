/** Pause between two catalogue pages. A whole catalogue then takes about three minutes. */
const PAGE_PAUSE_MS = 500;

/**
 * How many pages of each catalogue a build reads. Preview deployments are not indexed, and reading
 * everything on each push took the catalogue offline (#145), so they only check that prerendering works.
 */
function maxPages(env) {
  if (env.SEO_MAX_PAGES) return Number(env.SEO_MAX_PAGES);
  return env.VERCEL_ENV && env.VERCEL_ENV !== 'production' ? 2 : 300;
}

module.exports = { maxPages, PAGE_PAUSE_MS };
