import type { YaldaPhase } from './date';

export const GREETING: Record<Exclude<YaldaPhase, 'off'>, { title: string; body: string }> = {
  before: {
    title: 'پیشاپیش یلدایتان مبارک',
    body: 'بلندترین شب سال نزدیک است. از حالا یک فیلم خوب برای دورهمی کنار بگذارید.',
  },
  night: {
    title: 'یلدایتان مبارک',
    body: 'بلندترین شب سال است؛ انار و هندوانه با شما، فیلم با ویسپار. دلتان گرم و جمعتان جمع.',
  },
  after: {
    title: 'یلدایتان مبارک',
    body: 'شب بلند گذشت و روزها دوباره بلند می‌شوند. زمستانتان گرم و پر از قصه‌های خوب.',
  },
};

/** The start screen's greeting on the days of Yalda, signed by the maker of the app. */
export const SPLASH_WISH: Record<Exclude<YaldaPhase, 'off'>, string> = {
  before: 'پیشاپیش یلدا بر همه‌ی مردم ایران مبارک',
  night: 'یلدا بر همه‌ی مردم ایران مبارک',
  after: 'یلدا بر همه‌ی مردم ایران مبارک',
};
export const SPLASH_HOPE = 'امیدوارم این بلندترین شب سال، آغاز روزهایی روشن و پر از شادی و خوشبختی برای همه‌ی شما باشد.';
export const SPLASH_SIGNATURE = 'احسان فضلی';
