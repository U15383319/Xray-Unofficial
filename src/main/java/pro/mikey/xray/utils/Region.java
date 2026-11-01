package pro.mikey.xray.utils;

import net.minecraft.world.level.ChunkPos;

/**
 * A bounding box representing a world 3D area in both world and chunk coords.
 */
public class Region {

	public final int minX, minY, minZ, maxX, maxY, maxZ;
	public final int minChunkX, minChunkY, minChunkZ, maxChunkX, maxChunkY, maxChunkZ;

	/**
	 * The chunks around a center chunk, over the whole height of the world
	 * @param center the chunk in the middle
	 * @param halfRange how many chunks on each side of it
	 * @param minY the world's lowest block
	 * @param maxY the world's highest block
	 */
	public Region(ChunkPos center, int halfRange, int minY, int maxY)
	{
		minChunkX = center.x - halfRange;
		maxChunkX = center.x + halfRange;
		minChunkZ = center.z - halfRange;
		maxChunkZ = center.z + halfRange;
		minChunkY = minY >> 4;
		maxChunkY = maxY >> 4;

		minX = minChunkX << 4;
		maxX = (maxChunkX << 4) + 15;
		minZ = minChunkZ << 4;
		maxZ = (maxChunkZ << 4) + 15;
		this.minY = minY;
		this.maxY = maxY;
	}
}
