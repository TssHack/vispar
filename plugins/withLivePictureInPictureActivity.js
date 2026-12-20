/**
 * Keeps Android picture-in-picture working after every kind of app start.
 *
 * expo-video reads the current activity once, while its module is created. React Native creates
 * modules in parallel with the activity resuming, so that read is sometimes null and the app can then
 * never enter picture-in-picture until it is killed. The reference also goes stale when Android
 * recreates the activity. Looking the activity up on each use fixes both.
 *
 * package.json builds expo-video from source (`expo.autolinking.android.buildFromSource`); the
 * prebuilt library would ignore this change. An update that changes the line stops the build here
 * instead of silently dropping the fix.
 */
const fs = require('node:fs');
const path = require('node:path');
const { withDangerousMod } = require('expo/config-plugins');

const BROKEN = 'private val mainActivity = WeakReference(appContext.currentActivity)';
const FIXED = 'private val mainActivity get() = WeakReference(appContext.get()?.currentActivity)';

function patchSource(src) {
  if (src.includes(FIXED)) return src;
  if (src.split(BROKEN).length !== 2) {
    throw new Error('expo-video changed how PictureInPictureManager finds its activity; check plugins/withLivePictureInPictureActivity.js against the new version.');
  }
  return src.replace(BROKEN, FIXED);
}

function managerFile(projectRoot) {
  const root = path.dirname(require.resolve('expo-video/package.json', { paths: [projectRoot] }));
  return path.join(root, 'android/src/main/java/expo/modules/video/managers/PictureInPictureManager.kt');
}

module.exports = function withLivePictureInPictureActivity(config) {
  return withDangerousMod(config, [
    'android',
    (cfg) => {
      const file = managerFile(cfg.modRequest.projectRoot);
      fs.writeFileSync(file, patchSource(fs.readFileSync(file, 'utf8')));
      return cfg;
    },
  ]);
};

module.exports.patchSource = patchSource;
module.exports.managerFile = managerFile;
