// SPDX-License-Identifier: GPL-3.0-only
package my.ytmhu;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.os.Build;

/** An optional device effect for the authorized local playback session. */
final class NativePeakLimiter {
    private AudioEffect effect;
    private int attemptedSession, attemptedThreshold;

    static boolean supported() {
        if (Build.VERSION.SDK_INT < 28) return false;
        try { return Api28.available(); }
        catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    static int threshold(int decibels) { return Math.min(-1, Math.max(-12, decibels)); }

    void apply(int session, int decibels) {
        if (Build.VERSION.SDK_INT < 28 || session <= 0) { release(); return; }
        int ceiling = threshold(decibels);
        if (session == attemptedSession && ceiling == attemptedThreshold) return;
        release();
        attemptedSession = session;
        attemptedThreshold = ceiling;
        try {
            if (Api28.available()) {
                effect = Api28.create(session, ceiling);
                if (!effect.hasControl() || effect.setEnabled(true) != AudioEffect.SUCCESS) closeEffect();
            }
        } catch (RuntimeException | LinkageError unavailable) {
            closeEffect();
        }
    }

    void release() {
        attemptedSession = 0;
        closeEffect();
    }

    private void closeEffect() {
        if (effect == null) return;
        AudioEffect old = effect;
        effect = null;
        try { old.release(); }
        catch (RuntimeException unavailable) { /* Some vendors release the effect with the player. */ }
    }

    private static final class Api28 {
        static boolean available() {
            AudioEffect.Descriptor[] effects = AudioEffect.queryEffects();
            if (effects != null) for (AudioEffect.Descriptor descriptor : effects) {
                if (AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING.equals(descriptor.type)) return true;
            }
            return false;
        }

        static AudioEffect create(int session, int threshold) {
            DynamicsProcessing.Limiter limiter = new DynamicsProcessing.Limiter(true, true, 0,
                    2f, 100f, 20f, threshold, 0f);
            DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2,
                    false, 0, false, 0, false, 0, true).setLimiterAllChannelsTo(limiter).build();
            return new DynamicsProcessing(0, session, config);
        }
    }
}
