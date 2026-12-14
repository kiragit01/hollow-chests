package chest3d;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

/**
 * Dev only (the demo's): films of the game for the mod's page. Acts run one after another, frame by frame, moving the
 * game's idea of the mouse as a hand would; the frames go to ffmpeg (on the PATH), into film/(name).mp4 of the game's
 * folder. Alone in a world the game's clock goes by the film's: a frame is 1/30 s however long it took to draw. On a
 * server ({@link #live}) it is the real clock, and the frames are taken as their time comes.
 */
final class Film {
    private static final int FPS = 30;
    private static final long FRAME = 1_000_000_000L / FPS;

    private record Act(double seconds, Runnable start, DoubleConsumer each) {}

    private static final Deque<Act> acts = new ArrayDeque<>();
    private static Act now;
    private static double gone;
    static boolean live;
    /** The frames are taken; off while the scene changes. */
    private static boolean rolling;
    private static Process ffmpeg;
    private static WritableByteChannel out;
    private static ByteBuffer pixels;
    private static long lastReal, lastFrame;
    /** The game's clock less the real one; and the game's clock itself while the film has it ({@link #held}). */
    private static volatile long behind, clock;
    private static volatile boolean held;
    static double mouseX, mouseY;

    private Film() {}

    static void register() {
        Util.timeSource = () -> held ? clock : System.nanoTime() + behind;
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> before());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> after());
    }

    // ---- what is done

    /** {@code each} gets how much of the act is done, 0 to 1, every frame of it. */
    static void act(double seconds, Runnable start, DoubleConsumer each) {
        acts.add(new Act(seconds, start, each));
    }

    static void act(Runnable what) {
        act(0, what, f -> {});
    }

    static void pause(double seconds) {
        act(seconds, () -> {}, f -> {});
    }

    /** The mouse to a point of the world, found when it sets out: off slowly, there slowly. Null: it stays. */
    static void glideTo(double seconds, Supplier<Vec3> to) {
        double[] way = new double[4];
        act(seconds, () -> {
            Vec3 p = screen() == null ? null : to.get();
            double[] t = p == null ? new double[]{mouseX, mouseY} : screen().view().toGui(p, screen().width, screen().height);
            way[0] = mouseX;
            way[1] = mouseY;
            way[2] = t[0];
            way[3] = t[1];
        }, f -> {
            double k = f * f * (3 - 2 * f);
            mouse(way[0] + (way[2] - way[0]) * k, way[1] + (way[3] - way[1]) * k);
        });
    }

    static void mouse(double x, double y) {
        mouseX = x;
        mouseY = y;
        Demo.pointAtGui(x, y);
    }

    static void click() {
        act(() -> {
            if (screen() == null) return;
            screen().mouseClicked(mouseX, mouseY, 0);
            screen().mouseReleased(mouseX, mouseY, 0);
        });
    }

    static ChestViewScreen screen() {
        return Minecraft.getInstance().screen instanceof ChestViewScreen s ? s : null;
    }

    static boolean done() {
        return acts.isEmpty() && now == null;
    }

    // ---- the camera

    /** From here on the frames are taken, into this film (the one begun, after a {@link #cut}). */
    static void roll(String name) {
        act(() -> {
            var target = Minecraft.getInstance().getMainRenderTarget();
            try {
                if (ffmpeg == null) {
                    File dir = new File(Minecraft.getInstance().gameDirectory, "film");
                    dir.mkdirs();
                    ffmpeg = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", target.width + "x" + target.height, "-r", "" + FPS,
                            "-i", "-", "-vf", "vflip", "-c:v", "libx264", "-preset", "fast", "-crf", "12", "-pix_fmt", "yuv444p", new File(dir, name + ".mp4").getPath())
                            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                    out = Channels.newChannel(ffmpeg.getOutputStream());
                    pixels = MemoryUtil.memAlloc(target.width * target.height * 4);
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            rolling = true;
            lastFrame = System.nanoTime();
        });
    }

    static void cut() {
        act(() -> rolling = false);
    }

    /** The film is done. */
    static void wrap() {
        act(() -> {
            rolling = false;
            try {
                out.close();
                Chest3D.LOGGER.info("[demo] film done, ffmpeg's exit {}", ffmpeg.waitFor());
            } catch (IOException | InterruptedException e) {
                throw new IllegalStateException(e);
            }
            MemoryUtil.memFree(pixels);
            ffmpeg = null;
        });
    }

    private static void before() {
        long real = System.nanoTime();
        boolean hold = !done() && !live;
        if (hold && !held) clock = real + behind;
        else if (!hold && held) behind = clock - real;
        if (hold) clock += FRAME;
        held = hold;
        double dt = hold ? 1.0 / FPS : Math.min(0.1, (real - lastReal) / 1e9);
        lastReal = real;
        while (true) { // acts that take no time, up to one that does
            if (now == null) {
                if ((now = acts.poll()) == null) return;
                gone = 0;
                now.start.run();
            }
            boolean instant = now.seconds <= 0;
            if (!instant) gone += dt;
            now.each.accept(instant ? 1 : Math.min(1, gone / now.seconds));
            if (!instant && gone < now.seconds) return;
            now = null;
            if (!instant) return;
        }
    }

    private static void after() {
        if (!rolling) return;
        long times = live ? (System.nanoTime() - lastFrame) / FRAME : 1;
        if (times == 0) return;
        lastFrame += times * FRAME;
        Minecraft.getInstance().getMainRenderTarget().bindRead();
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        pixels.clear();
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        try {
            for (long i = 0; i < times; i++) {
                pixels.rewind();
                while (pixels.hasRemaining()) out.write(pixels);
            }
        } catch (IOException e) {
            throw new IllegalStateException("ffmpeg is gone", e);
        }
    }
}
