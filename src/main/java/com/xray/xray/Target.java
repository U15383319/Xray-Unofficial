package com.xray.xray;

import com.xray.Configuration;
import com.xray.reference.block.BlockData;
import com.xray.utils.PerfStats;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * Finds the group of found blocks the crosshair points at, through any walls, highlights it and tells the
 * HUD what it is. Vanilla's own targeting can't be used as it stops at the first solid block.
 *
 * A block counts as pointed at when it's within a small angle of the line of sight, so far away blocks
 * aren't harder to aim at than close ones. When several are, the one closest to the line of sight wins,
 * and among those right under the crosshair the nearest one.
 *
 * Only blocks you can actually see count: with fading on, blocks whose outline has faded below
 * {@link #MIN_VISIBLE_ALPHA} can't be targeted. Render thread only.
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
    // Off the crosshair, the current target is kept until another one is clearly closer to it
    private static final double SWITCH_MARGIN = Math.toRadians( 0.5 );
    // Pointing straight at a block, below this angle off the line of sight
    private static final double ON_TARGET = 1e-4;
    // Outlines fainter than this (see the distance fade in RenderEnqueue) are too hard to see to target
    private static final double MIN_VISIBLE_ALPHA = 0.3;
    // Huge groups are still named but not highlighted, their outline isn't worth rebuilding
    private static final int MAX_HIGHLIGHT_BLOCKS = 20000;

    private static ScanHits.Group current;
    private static Info info;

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
        if( !Configuration.showTargetName || groups.isEmpty() ) {
            current = null;
            info = null;
            return;
        }

        boolean perf = PerfStats.enabled();
        long start = perf ? System.nanoTime() : 0;

        Vec3d eye = viewer.getPositionEyes( partialTicks );
        Vec3d look = viewer.getLook( partialTicks );

        // Same distance as the outline fade: from the feet to the block's corner
        Vec3d feet = eye.subtract( 0, viewer.getEyeHeight(), 0 );
        double maxDistance = Configuration.shouldFade ? Controller.getRadius() * (1 - MIN_VISIBLE_ALPHA) : Double.MAX_VALUE;
        double maxDistanceSq = maxDistance * maxDistance;

        ScanHits.Group best = null, previous = null;
        double bestAngle = 0, bestDistance = 0, previousAngle = 0, previousDistance = 0;
        double[] result = new double[2];

        for( ScanHits.Group group : groups )
        {
            if( group.distanceSq > (maxDistance + 2) * (maxDistance + 2) )
                continue; // even its closest block has faded out

            if( !nearLineOfSight( group, eye, look ) || !closestBlock( group, eye, look, feet, maxDistanceSq, result ) )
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
     * Cheap test against the group's bounding box, grown by how far off the line of sight we accept at
     * that distance, so only groups that can possibly be targeted have their blocks checked
     */
    private static boolean nearLineOfSight( ScanHits.Group group, Vec3d eye, Vec3d look )
    {
        double cx = (group.minX + group.maxX) / 2.0 - eye.x, cy = (group.minY + group.maxY) / 2.0 - eye.y, cz = (group.minZ + group.maxZ) / 2.0 - eye.z;
        double halfDiagonal = Math.sqrt( Math.pow( group.maxX - group.minX, 2 ) + Math.pow( group.maxY - group.minY, 2 ) + Math.pow( group.maxZ - group.minZ, 2 ) ) / 2;
        double pad = 0.5 + (Math.sqrt( cx * cx + cy * cy + cz * cz ) + halfDiagonal) * Math.tan( MAX_ANGLE );

        // Slab test of the ray against the grown box
        double near = 0, far = Double.MAX_VALUE;
        double[] origin = { eye.x, eye.y, eye.z }, direction = { look.x, look.y, look.z };
        double[] min = { group.minX - pad, group.minY - pad, group.minZ - pad }, max = { group.maxX + pad, group.maxY + pad, group.maxZ + pad };
        for( int axis = 0; axis < 3; axis++ )
        {
            if( Math.abs( direction[axis] ) < 1e-9 ) {
                if( origin[axis] < min[axis] || origin[axis] > max[axis] )
                    return false;
                continue;
            }

            double t1 = (min[axis] - origin[axis]) / direction[axis], t2 = (max[axis] - origin[axis]) / direction[axis];
            near = Math.max( near, Math.min( t1, t2 ) );
            far = Math.min( far, Math.max( t1, t2 ) );
            if( near > far )
                return false;
        }

        return true;
    }

    /**
     * Finds the group's visible block closest to the line of sight
     * @param maxDistanceSq blocks further than this from the feet have faded out and are skipped
     * @param result receives the angle off the line of sight (0 when the crosshair is on the block) and the distance
     * @return false if none of its blocks is close enough
     */
    private static boolean closestBlock( ScanHits.Group group, Vec3d eye, Vec3d look, Vec3d feet, double maxDistanceSq, double[] result )
    {
        double bestAngle = Double.MAX_VALUE, bestDistance = Double.MAX_VALUE;
        for( int i = 0; i < group.count; i++ )
        {
            double fx = group.xs[i] - feet.x, fy = group.ys[i] - feet.y, fz = group.zs[i] - feet.z;
            if( fx * fx + fy * fy + fz * fz > maxDistanceSq )
                continue;

            double vx = group.xs[i] + 0.5 - eye.x, vy = group.ys[i] + 0.5 - eye.y, vz = group.zs[i] + 0.5 - eye.z;
            double distance = Math.sqrt( vx * vx + vy * vy + vz * vz );

            double angle = 0;
            if( distance > 0.5 )
            {
                double cos = (vx * look.x + vy * look.y + vz * look.z) / distance;
                if( cos <= 0 )
                    continue; // behind us

                // Angle to the centre, minus how wide the block looks from here
                angle = Math.max( 0, Math.acos( Math.min( 1, cos ) ) - Math.atan( 0.5 / distance ) );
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
     * Draws the targeted group's outline again, thicker and at full opacity. Called by {@link Render} with
     * its line drawing state set up.
     */
    static void drawHighlight( double cameraX, double cameraY, double cameraZ )
    {
        ScanHits.Group group = current;
        if( group == null || !Configuration.showTargetName )
            return;

        if( group != highlighted )
            rebuildHighlight( group );

        if( highlight.isEmpty() )
            return;

        GlStateManager.pushMatrix();
        GlStateManager.translate( originX - cameraX, originY - cameraY, originZ - cameraZ );
        Render.drawLines( highlight, (float) Configuration.outlineThickness + 2 );
        GlStateManager.popMatrix();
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

        buffer.begin( GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR );
        ScanHits.of( group ).writeOutlines( buffer, originX, originY, originZ, Configuration.mergeOutlines );
        buffer.finishDrawing();
        highlight.upload( buffer );
    }
}
