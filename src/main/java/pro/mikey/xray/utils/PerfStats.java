package pro.mikey.xray.utils;

import net.minecraft.client.Minecraft;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.XRay;

import java.lang.management.ManagementFactory;
import java.util.Locale;

/**
 * Collects scan and render timings and logs a summary every few seconds when performance logging is on.
 *
 * Scan numbers are recorded from the scan threads, render numbers from the render thread. Render times
 * are CPU time spent issuing GL calls, not GPU time.
 */
public class PerfStats
{
    private static final long REPORT_INTERVAL_NS = 5_000_000_000L;

    private static final com.sun.management.ThreadMXBean THREADS = threadBean();

    private static int scans, running, maxRunning;
    private static long scanNanos, scanMaxNanos, scanBlocks, scanHits, scanAllocated;

    private static int builds;
    private static long buildNanos, buildMaxNanos;
    private static int vertices;

    private static int frames;
    private static long drawNanos, drawMaxNanos;
    private static int uploads;
    private static long uploadNanos, uploadMaxNanos;
    private static int picks;
    private static long pickNanos, pickMaxNanos;

    private static long lastReport = System.nanoTime();

    public static boolean enabled()
    {
        return Configuration.general.performanceLogging.get();
    }

    /**
     * @return bytes allocated so far by the current thread, or -1 if the JVM can't tell us
     */
    public static long threadAllocatedBytes()
    {
        if( THREADS == null )
            return -1;

        return THREADS.getThreadAllocatedBytes( Thread.currentThread().getId() );
    }

    /**
     * A scan starts, to see how many run at the same time
     */
    public static synchronized void scanStarted()
    {
        running++;
        maxRunning = Math.max( maxRunning, running );
    }

    public static synchronized void recordScan( long nanos, long blocks, int hits, long allocated )
    {
        running = Math.max( 0, running - 1 );
        scans++;
        scanNanos += nanos;
        scanMaxNanos = Math.max( scanMaxNanos, nanos );
        scanBlocks += blocks;
        scanHits += hits;
        if( allocated >= 0 )
            scanAllocated += allocated;
    }

    /**
     * Outline vertices built on the scan thread
     */
    public static synchronized void recordBuild( long nanos, int vertexCount )
    {
        builds++;
        buildNanos += nanos;
        buildMaxNanos = Math.max( buildMaxNanos, nanos );
        vertices = vertexCount;
    }

    public static synchronized void recordDraw( long nanos )
    {
        frames++;
        drawNanos += nanos;
        drawMaxNanos = Math.max( drawMaxNanos, nanos );
    }

    /**
     * Built vertices uploaded to the GPU on the render thread, already included in the draw time
     */
    public static synchronized void recordUpload( long nanos )
    {
        uploads++;
        uploadNanos += nanos;
        uploadMaxNanos = Math.max( uploadMaxNanos, nanos );
    }

    /**
     * Finding the looked-at group, once per frame on the render thread
     */
    public static synchronized void recordPick( long nanos )
    {
        picks++;
        pickNanos += nanos;
        pickMaxNanos = Math.max( pickMaxNanos, nanos );
    }

    /**
     * Logs and resets the counters once per interval. Call once per frame from the render thread.
     */
    public static synchronized void maybeReport()
    {
        long now = System.nanoTime();
        if( now - lastReport < REPORT_INTERVAL_NS )
            return;

        lastReport = now;
        if( scans == 0 && frames == 0 )
            return;

        XRay.logger.info( String.format( Locale.ROOT,
                "[perf] fps=%d | scans=%d concurrent max=%d avg=%.1fms max=%.1fms blocks/scan=%d hits/scan=%d alloc/scan=%.1fMB"
                        + " | builds=%d avg=%.2fms max=%.2fms vertices=%d"
                        + " | frames=%d draw avg=%.3fms max=%.3fms | uploads=%d avg=%.2fms max=%.2fms"
                        + " | picks=%d avg=%.3fms max=%.3fms",
                fps(),
                scans, maxRunning, avgMs( scanNanos, scans ), scanMaxNanos / 1e6, scans == 0 ? 0 : scanBlocks / scans,
                scans == 0 ? 0 : scanHits / scans, scans == 0 ? 0 : scanAllocated / (double) scans / (1024 * 1024),
                builds, avgMs( buildNanos, builds ), buildMaxNanos / 1e6, vertices,
                frames, avgMs( drawNanos, frames ), drawMaxNanos / 1e6,
                uploads, avgMs( uploadNanos, uploads ), uploadMaxNanos / 1e6,
                picks, avgMs( pickNanos, picks ), pickMaxNanos / 1e6
        ) );

        scans = 0;
        maxRunning = running;
        scanNanos = scanMaxNanos = scanBlocks = scanHits = scanAllocated = 0;
        builds = 0;
        buildNanos = buildMaxNanos = 0;
        frames = 0;
        drawNanos = drawMaxNanos = 0;
        uploads = 0;
        uploadNanos = uploadMaxNanos = 0;
        picks = 0;
        pickNanos = pickMaxNanos = 0;
    }

    private static int fps()
    {
        // The F3 summary starts with the frame rate, e.g. "123 fps T: ..."
        String debug = Minecraft.getInstance().fpsString;
        try {
            return Integer.parseInt( debug.substring( 0, debug.indexOf( ' ' ) ) );
        }
        catch( RuntimeException e ) {
            return -1;
        }
    }

    private static double avgMs( long nanos, int count )
    {
        return count == 0 ? 0 : nanos / (double) count / 1e6;
    }

    private static com.sun.management.ThreadMXBean threadBean()
    {
        try {
            java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
            if( bean instanceof com.sun.management.ThreadMXBean ) {
                com.sun.management.ThreadMXBean sunBean = (com.sun.management.ThreadMXBean) bean;
                if( sunBean.isThreadAllocatedMemorySupported() ) {
                    sunBean.setThreadAllocatedMemoryEnabled( true );
                    return sunBean;
                }
            }
        }
        catch( Throwable ignored ) {}

        return null;
    }
}
