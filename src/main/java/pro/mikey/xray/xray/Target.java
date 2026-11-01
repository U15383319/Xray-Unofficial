package pro.mikey.xray.xray;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Matrix4f;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.PerfStats;

import java.util.List;

/**
 * Finds the group of found blocks the crosshair points at, through any walls, highlights it and tells the
 * HUD what it is. Vanilla's own targeting can't be used as it stops at the first solid block.
 *
 * A block counts as pointed at when it's within a small angle of the line of sight, so far away blocks
 * aren't harder to aim at than close ones. When several are, the one closest to the line of sight wins,
 * and among those right under the crosshair the nearest one. Render thread only.
 */
public final class Target
{
    /**
     * What the HUD shows about the targeted group
     */
    public static final class Info
    {
        public final BlockData entry;
        public final int count;
        public final int distance; // blocks from the eyes to the pointed at block

        Info( BlockData entry, int count, int distance )
        {
            this.entry = entry;
            this.count = count;
            this.distance = distance;
        }
    }

    private static final double MAX_ANGLE = Math.toRadians( 2.5 );
    private static final double TAN_MAX_ANGLE = Math.tan( MAX_ANGLE );
    // Off the crosshair, the current target is kept until another one is clearly closer to it
    private static final double SWITCH_MARGIN = Math.toRadians( 0.5 );
    // Pointing straight at a block, below this angle off the line of sight
    private static final double ON_TARGET = 1e-4;
    // Huge groups are still named but not highlighted, their outline isn't worth rebuilding
    private static final int MAX_HIGHLIGHT_BLOCKS = 20000;

    private static ScanHits.Group current;
    private static Info info;

    // What the current target was picked from, nothing needs picking again while it's unchanged
    private static List<ScanHits.Group> pickedGroups;
    private static Vec3 pickedEye, pickedLook;

    private static final LineMesh highlight = new LineMesh();
    private static ScanHits.Group highlighted;
    private static int originX, originY, originZ;
    private static BufferBuilder buffer;

    private Target() {}

    /**
     * @return the targeted group's details, or null when nothing is pointed at
     */
    public static Info getInfo()
    {
        return info;
    }

    /**
     * Call once per frame before the outlines are drawn
     */
    public static void update( Entity viewer, float partialTicks )
    {
        List<ScanHits.Group> groups = Render.getGroups();
        if( viewer == null || !Configuration.general.showTargetName.get() || groups.isEmpty() ) {
            current = null;
            info = null;
            pickedGroups = null;
            return;
        }

        Vec3 eye = viewer.getEyePosition( partialTicks );
        Vec3 look = viewer.getViewVector( partialTicks );
        if( groups == pickedGroups && eye.equals( pickedEye ) && look.equals( pickedLook ) )
            return; // standing still and looking at the same spot

        pickedGroups = groups;
        pickedEye = eye;
        pickedLook = look;

        boolean perf = PerfStats.enabled();
        long start = perf ? System.nanoTime() : 0;

        ScanHits.Group best = null, previous = null;
        double bestAngle = 0, bestDistance = 0, previousAngle = 0, previousDistance = 0;
        double[] result = new double[2];

        for( ScanHits.Group group : groups )
        {
            if( !nearLineOfSight( group, eye, look ) || !closestBlock( group, eye, look, result ) )
                continue;

            if( current != null && group.entry == current.entry && group.contains( current.xs[0], current.ys[0], current.zs[0] ) ) {
                previous = group;
                previousAngle = result[0];
                previousDistance = result[1];
            }

            if( best == null || isBetter( result[0], result[1], bestAngle, bestDistance ) ) {
                best = group;
                bestAngle = result[0];
                bestDistance = result[1];
            }
        }

        // Without a block right under the crosshair, don't flicker between two groups at a similar angle
        if( previous != null && previous != best && bestAngle > ON_TARGET && previousAngle <= bestAngle + SWITCH_MARGIN ) {
            best = previous;
            bestDistance = previousDistance;
        }

        current = best;
        info = best == null ? null : new Info( best.entry, best.count, (int) Math.round( bestDistance ) );

        if( perf )
            PerfStats.recordPick( System.nanoTime() - start );
    }

    private static boolean isBetter( double angle, double distance, double bestAngle, double bestDistance )
    {
        if( Math.abs( angle - bestAngle ) <= ON_TARGET )
            return distance < bestDistance;

        return angle < bestAngle;
    }

    /**
     * Cheap test against a sphere around the group, grown by how far off the line of sight we accept at
     * that distance, so only groups that can possibly be targeted have their blocks checked
     */
    private static boolean nearLineOfSight( ScanHits.Group group, Vec3 eye, Vec3 look )
    {
        double vx = group.centerX - eye.x, vy = group.centerY - eye.y, vz = group.centerZ - eye.z;
        double along = vx * look.x + vy * look.y + vz * look.z;
        if( along < -group.radius )
            return false; // entirely behind us

        double distanceSq = vx * vx + vy * vy + vz * vz;
        double reach = group.radius + 0.5 + (Math.sqrt( distanceSq ) + group.radius) * TAN_MAX_ANGLE;
        return distanceSq - along * along <= reach * reach;
    }

    /**
     * Finds the group's block closest to the line of sight
     * @param result receives the angle off the line of sight (0 when the crosshair is on the block) and the distance
     * @return false if none of its blocks is close enough
     */
    private static boolean closestBlock( ScanHits.Group group, Vec3 eye, Vec3 look, double[] result )
    {
        double bestAngle = Double.MAX_VALUE, bestDistance = Double.MAX_VALUE;
        for( int i = 0; i < group.count; i++ )
        {
            double vx = group.xs[i] + 0.5 - eye.x, vy = group.ys[i] + 0.5 - eye.y, vz = group.zs[i] + 0.5 - eye.z;
            double distanceSq = vx * vx + vy * vy + vz * vz;
            double distance = Math.sqrt( distanceSq );

            double angle = 0;
            if( distance > 0.5 )
            {
                double along = vx * look.x + vy * look.y + vz * look.z;
                if( along <= 0 )
                    continue; // behind us

                // Clearly too far off the line of sight, without the trigonometry below
                double reach = distance * TAN_MAX_ANGLE + 0.5;
                if( distanceSq - along * along > reach * reach )
                    continue;

                // Angle to the centre, minus how wide the block looks from here
                angle = Math.max( 0, Math.acos( Math.min( 1, along / distance ) ) - Math.atan( 0.5 / distance ) );
            }

            if( angle <= MAX_ANGLE && isBetter( angle, distance, bestAngle, bestDistance ) ) {
                bestAngle = angle;
                bestDistance = distance;
            }
        }

        result[0] = bestAngle;
        result[1] = bestDistance;
        return bestAngle <= MAX_ANGLE;
    }

    /**
     * Draws the targeted group's outline again, thicker. Called by {@link Render} with its line drawing
     * state set up.
     * @param stack the world's matrix stack, at the camera
     */
    static void drawHighlight( PoseStack stack, Vec3 camera, Matrix4f projection )
    {
        ScanHits.Group group = current;
        if( group == null || !Configuration.general.showTargetName.get() )
            return;

        if( group != highlighted )
            rebuildHighlight( group );

        if( highlight.isEmpty() )
            return;

        stack.pushPose();
        stack.translate( originX - camera.x, originY - camera.y, originZ - camera.z );
        Render.drawLines( highlight, stack.last().pose(), projection, Render.lineRadius() + 1 );
        stack.popPose();
    }

    private static void rebuildHighlight( ScanHits.Group group )
    {
        highlighted = group;
        if( group.count > MAX_HIGHLIGHT_BLOCKS ) {
            highlight.clear();
            return;
        }

        if( buffer == null )
            buffer = new BufferBuilder( 4096 );

        originX = group.xs[0];
        originY = group.ys[0];
        originZ = group.zs[0];

        buffer.discard();
        buffer.begin( VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR );
        int vertexCount = ScanHits.of( group ).writeOutlines( buffer, originX, originY, originZ, Configuration.general.mergeOutlines.get() );
        buffer.end();
        highlight.upload( buffer, vertexCount );
    }
}
