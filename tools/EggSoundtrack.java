import com.butcher.anim.EggTimeline;
import com.butcher.anim.EggTimeline.Dragon;
import com.butcher.anim.EggTimeline.Drop;
import com.butcher.audio.EggSound;
import com.butcher.audio.SynthEngine;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.File;

/**
 * Renders the Egg's soundtrack (the Ender Dragon) to WAV files - the only way to hear it without the game.
 *
 *   java -cp "out" EggSoundtrack <outdir> <seed> DROP...
 */
public final class EggSoundtrack {

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        long seed = Long.parseLong(args[1]);
        int rate = (int) SynthEngine.SAMPLE_RATE;
        for (int a = 2; a < args.length; a++) {
            Drop d = Drop.valueOf(args[a]);
            EggTimeline tl = new EggTimeline(d, Dragon.SUPERIOR, 8, seed);
            float seconds = tl.total() / 1000f + 2.5f;
            float[] mix = SeraphSoundtrack.render(EggSound.schedule(tl), seconds);
            float peak = 0f;
            for (float v : mix) peak = Math.max(peak, Math.abs(v));
            float gain = peak > 0.98f ? 0.98f / peak : 1f;
            byte[] pcm = new byte[mix.length * 2];
            for (int i = 0; i < mix.length; i++) {
                int s = Math.round(Math.max(-1f, Math.min(1f, mix[i] * gain)) * 32767f);
                pcm[i * 2] = (byte) s;
                pcm[i * 2 + 1] = (byte) (s >> 8);
            }
            AudioFormat fmt = new AudioFormat(rate, 16, 2, true, false);
            File f = new File(dir, "egg_" + d.name().toLowerCase() + ".wav");
            AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm), fmt, mix.length / 2), AudioFileFormat.Type.WAVE, f);
            System.out.printf("%s: %.1f s, peak %.3f%s%n", d, seconds, peak, gain < 1f ? " (normalised)" : "");
        }
    }
}
