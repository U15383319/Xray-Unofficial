package com.xray.utils;

/**
 * Outline of a group of unit cubes: only the edges of the group's outer surface are emitted, so adjacent
 * blocks of the same kind read as one shape instead of a grid.
 *
 * Each cube edge is shared by 4 cells. Looking at which of them belong to the group:
 * 1 or 3 filled (convex or concave corner) and 2 diagonal ones are real edges, 2 side by side lie on a flat
 * face and 4 are inside the group. A real edge is emitted once, by the first of its filled cells.
 */
public final class CubeOutline
{
    public interface Cells
    {
        /**
         * @return true if the cell at these coordinates belongs to the same group
         */
        boolean filled( int x, int y, int z );
    }

    public interface EdgeSink
    {
        void edge( int x1, int y1, int z1, int x2, int y2, int z2 );
    }

    // Unit vectors of the X, Y and Z axes
    private static final int[][] UNIT = { { 1, 0, 0 }, { 0, 1, 0 }, { 0, 0, 1 } };

    private CubeOutline() {}

    /**
     * Emits the outer edges that the cube at x, y, z is responsible for
     */
    public static void edges( int x, int y, int z, Cells cells, EdgeSink sink )
    {
        // For an edge along `axis`, b and c are the two other axes
        for( int axis = 0; axis < 3; axis++ )
        {
            int[] a = UNIT[axis], b = UNIT[(axis + 1) % 3], c = UNIT[(axis + 2) % 3];
            for( int ob = 0; ob <= 1; ob++ )
            {
                for( int oc = 0; oc <= 1; oc++ )
                {
                    // Which side of our cube the edge is on, along b and c
                    int sb = ob == 1 ? 1 : -1, sc = oc == 1 ? 1 : -1;

                    boolean o1 = cells.filled( x + sb * b[0], y + sb * b[1], z + sb * b[2] );
                    boolean o2 = cells.filled( x + sc * c[0], y + sc * c[1], z + sc * c[2] );
                    boolean o3 = cells.filled( x + sb * b[0] + sc * c[0], y + sb * b[1] + sc * c[1], z + sb * b[2] + sc * c[2] );

                    if( !isOuterEdge( o1, o2, o3 ) )
                        continue;

                    // Neighbours that come first (lower on b, then on c) own the edge instead
                    if( (o1 && sb < 0) || (o2 && sc < 0) || (o3 && sb < 0) )
                        continue;

                    int sx = x + ob * b[0] + oc * c[0], sy = y + ob * b[1] + oc * c[1], sz = z + ob * b[2] + oc * c[2];
                    sink.edge( sx, sy, sz, sx + a[0], sy + a[1], sz + a[2] );
                }
            }
        }
    }

    /**
     * @param o1 the cell next to ours across the first side of the edge
     * @param o2 the cell next to ours across the second side
     * @param o3 the cell diagonally across the edge
     */
    static boolean isOuterEdge( boolean o1, boolean o2, boolean o3 )
    {
        int filled = 1 + (o1 ? 1 : 0) + (o2 ? 1 : 0) + (o3 ? 1 : 0);
        return filled == 1 || filled == 3 || (filled == 2 && o3);
    }
}
