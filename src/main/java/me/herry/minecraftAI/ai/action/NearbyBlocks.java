package me.herry.minecraftAI.ai.action;

import me.herry.minecraftAI.ai.perception.PerceptionSystem;
import me.herry.minecraftAI.ai.perception.Visibility;
import me.herry.minecraftAI.ai.util.BlockPoint;
import me.herry.minecraftAI.ai.util.Positions;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

/**
 * 손이 닿는 범위에서 특정 블록(작업대, 화로 등)을 찾는다.
 */
public final class NearbyBlocks {
    public record AimHit(double aimX, double aimY, double aimZ, RayTraceResult hit) {}

    private static final double[][] AIM_OFFSETS = {
            {0.5, 0.5, 0.5},
            {0.5, 0.95, 0.5},
            {0.5, 0.05, 0.5},
            {0.95, 0.5, 0.5},
            {0.05, 0.5, 0.5},
            {0.5, 0.5, 0.95},
            {0.5, 0.5, 0.05},
            {0.95, 0.95, 0.5},
            {0.05, 0.95, 0.5},
            {0.5, 0.95, 0.95},
            {0.5, 0.95, 0.05}
    };

    static double[][] aimOffsets() {
        double[][] copy = new double[AIM_OFFSETS.length][];
        for (int i = 0; i < AIM_OFFSETS.length; i++) copy[i] = AIM_OFFSETS[i].clone();
        return copy;
    }

    private NearbyBlocks() {
    }

    public static @Nullable AimHit findVisibleHit(Player player, @Nullable BlockPoint point, double reach) {
        return findVisibleHit(player, point, reach, false);
    }

    public static @Nullable AimHit findVisibleHit(Player player, @Nullable BlockPoint point, double reach,
                                                  boolean ignorePassableBlocks) {
        if (point == null) return null;
        World world = player.getWorld();
        if (point.y() < world.getMinHeight() || point.y() >= world.getMaxHeight() || !Positions.isLoaded(world, point)) {
            return null;
        }
        Location eye = player.getEyeLocation();
        int minX = Math.min(eye.getBlockX(), point.x()) >> 4;
        int maxX = Math.max(eye.getBlockX(), point.x()) >> 4;
        int minZ = Math.min(eye.getBlockZ(), point.z()) >> 4;
        int maxZ = Math.max(eye.getBlockZ(), point.z()) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!world.isChunkLoaded(x, z)) return null;
            }
        }
        Block targetBlock = Positions.block(world, point);
        boolean passableTarget = ignorePassableBlocks && targetBlock.isPassable();
        if (eye.getBlockX() == point.x() && eye.getBlockY() == point.y() && eye.getBlockZ() == point.z()) {
            return passableTarget ? new AimHit(point.x() + 0.5, point.y() + 0.5, point.z() + 0.5, null) : null;
        }
        boolean nonOccludingTarget = passableTarget || !targetBlock.getType().isOccluding();
        boolean testUp;
        boolean testDown;
        boolean testEast;
        boolean testWest;
        boolean testSouth;
        boolean testNorth;
        if (passableTarget) {
            testUp = testDown = testEast = testWest = testSouth = testNorth = true;
        } else if (nonOccludingTarget) {
            testUp = faceExposed(world, point, BlockFace.UP);
            testDown = faceExposed(world, point, BlockFace.DOWN);
            testEast = faceExposed(world, point, BlockFace.EAST);
            testWest = faceExposed(world, point, BlockFace.WEST);
            testSouth = faceExposed(world, point, BlockFace.SOUTH);
            testNorth = faceExposed(world, point, BlockFace.NORTH);
            if (!testUp && !testDown && !testEast && !testWest && !testSouth && !testNorth) {
                return null;
            }
        } else {
            testUp = eye.getY() > point.y() + 1.0 && faceExposed(world, point, BlockFace.UP);
            testDown = eye.getY() < point.y() && faceExposed(world, point, BlockFace.DOWN);
            testEast = eye.getX() > point.x() + 1.0 && faceExposed(world, point, BlockFace.EAST);
            testWest = eye.getX() < point.x() && faceExposed(world, point, BlockFace.WEST);
            testSouth = eye.getZ() > point.z() + 1.0 && faceExposed(world, point, BlockFace.SOUTH);
            testNorth = eye.getZ() < point.z() && faceExposed(world, point, BlockFace.NORTH);
            if (!testUp && !testDown && !testEast && !testWest && !testSouth && !testNorth) {
                return null;
            }
        }
        double dxFromEye = point.x() + 0.5 - eye.getX();
        double dzFromEye = point.z() + 0.5 - eye.getZ();
        for (double[] off : AIM_OFFSETS) {
            if (!shouldTestOffset(off, testUp, testDown, testEast, testWest, testSouth, testNorth, dxFromEye, dzFromEye)) {
                continue;
            }
            double aimX = point.x() + off[0];
            double aimY = point.y() + off[1];
            double aimZ = point.z() + off[2];
            Vector dir = new Vector(aimX - eye.getX(), aimY - eye.getY(), aimZ - eye.getZ());
            double dist = dir.length();
            if (dist > reach) continue;
            if (passableTarget) {
                if (dist <= 1.0E-4) return new AimHit(aimX, aimY, aimZ, null);
                RayTraceResult hit = world.rayTraceBlocks(eye, dir.normalize(), dist - 1.0E-4,
                        FluidCollisionMode.NEVER, true);
                if (hit == null || hit.getHitBlock() == null || Positions.of(hit.getHitBlock()).equals(point)) {
                    return new AimHit(aimX, aimY, aimZ, hit);
                }
            } else {
                if (dist < 1.0E-6) continue;
                RayTraceResult hit = world.rayTraceBlocks(eye, dir.normalize(), Math.min(reach, dist + 0.25),
                        FluidCollisionMode.NEVER, ignorePassableBlocks);
                if (hit != null && hit.getHitBlock() != null && hit.getHitBlockFace() != null
                        && Positions.of(hit.getHitBlock()).equals(point)) {
                    return new AimHit(aimX, aimY, aimZ, hit);
                }
            }
        }
        return null;
    }

    private static boolean faceExposed(World world, BlockPoint point, BlockFace face) {
        int nx = point.x() + face.getModX();
        int ny = point.y() + face.getModY();
        int nz = point.z() + face.getModZ();
        if (ny < world.getMinHeight() || ny >= world.getMaxHeight()) return true;
        if (!world.isChunkLoaded(nx >> 4, nz >> 4)) return true;
        return !world.getType(nx, ny, nz).isOccluding();
    }

    static boolean shouldTestOffset(double[] off, boolean testUp, boolean testDown,
                                    boolean testEast, boolean testWest, boolean testSouth, boolean testNorth,
                                    double dxFromEye, double dzFromEye) {
        double ox = off[0], oy = off[1], oz = off[2];
        if (ox == 0.5 && oy == 0.5 && oz == 0.5) return true;
        if (ox == 0.5 && oy == 0.95 && oz == 0.5) return testUp;
        if (ox == 0.5 && oy == 0.05 && oz == 0.5) return testDown;
        if (ox == 0.95 && oy == 0.5 && oz == 0.5) return testEast;
        if (ox == 0.05 && oy == 0.5 && oz == 0.5) return testWest;
        if (ox == 0.5 && oy == 0.5 && oz == 0.95) return testSouth;
        if (ox == 0.5 && oy == 0.5 && oz == 0.05) return testNorth;
        if (ox == 0.95 && oy == 0.95 && oz == 0.5) return testUp && dxFromEye > 0;
        if (ox == 0.05 && oy == 0.95 && oz == 0.5) return testUp && dxFromEye < 0;
        if (ox == 0.5 && oy == 0.95 && oz == 0.95) return testUp && dzFromEye > 0;
        if (ox == 0.5 && oy == 0.95 && oz == 0.05) return testUp && dzFromEye < 0;
        return true;
    }

    public static @Nullable BlockPoint findInteractable(Player player, Material material, int radius) {
        var attr = player.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        double reach = Math.min(radius + 0.5, attr != null ? attr.getValue() : 4.5);
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        int ex = eye.getBlockX();
        int ey = eye.getBlockY();
        int ez = eye.getBlockZ();

        BlockPoint best = null;
        double bestDistance = radius + 0.5;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    BlockPoint point = new BlockPoint(ex + dx, ey + dy, ez + dz);
                    if (!is(world, point, material)) continue;
                    double distance = Positions.center(world, point).distance(eye);
                    if (distance <= bestDistance && findVisibleHit(player, point, reach) != null) {
                        bestDistance = distance;
                        best = point;
                    }
                }
            }
        }
        return best;
    }

    // 눈에서 radius + 0.5 칸 안에 있고 손이 닿는 가장 가까운 블록. 없으면 null.
    public static @Nullable BlockPoint find(Player player, Material material, int radius) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        int ex = eye.getBlockX();
        int ey = eye.getBlockY();
        int ez = eye.getBlockZ();

        BlockPoint best = null;
        double bestDistance = radius + 0.5;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    BlockPoint point = new BlockPoint(ex + dx, ey + dy, ez + dz);
                    if (!is(world, point, material)) continue;
                    double distance = Positions.center(world, point).distance(eye);
                    if (distance <= bestDistance && isUncovered(world, eye, point)) {
                        bestDistance = distance;
                        best = point;
                    }
                }
            }
        }
        return best;
    }

    /**
     * 눈에서 그 블록에 손이 닿는지. 거리 안에 있고, 사이를 꽉 찬 블록이 가로막고 있지 않아야 한다.
     * 실제 플레이어가 블록을 쓸 수 있는 조건과 같다. 벽 너머의 작업대나 화로는 가까워도 쓸 수 없다.
     */
    public static boolean canTouch(Player player, BlockPoint point, double reach) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        return Positions.center(world, point).distance(eye) <= reach && isUncovered(world, eye, point);
    }

    private static boolean isUncovered(World world, Location eye, BlockPoint point) {
        return Visibility.canSeeBlock(PerceptionSystem.opacityOf(world), eye.getX(), eye.getY(), eye.getZ(), point.x(), point.y(), point.z());
    }

    static boolean is(World world, @Nullable BlockPoint point, Material material) {
        if (point == null || point.y() < world.getMinHeight() || point.y() >= world.getMaxHeight()) return false;
        return Positions.isLoaded(world, point) && Positions.block(world, point).getType() == material;
    }
}
