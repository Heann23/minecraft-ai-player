package me.herry.minecraftAI.ai.learned;

import me.herry.minecraftAI.ai.AIPlayer;
import org.bukkit.FluidCollisionMode;
import org.bukkit.util.Vector;
import java.util.Arrays;
import java.util.ArrayList;

/** Eight yaw-offset sight rays at the current view pitch. No resource ranking or suggested movement. */
final class DirectionalPolicyContext {
    private static final double[] ANGLES = {-60, -30, -10, -2, 2, 10, 30, 60};
    static final int RANGE = 48;
    static final int DISTANCE_NORM = 16;
    private DirectionalPolicyContext() {}

    static double rayAngle(int ray) {
        if (ray < 0 || ray >= ANGLES.length) throw new IllegalArgumentException("invalid sight ray index");
        return ANGLES[ray];
    }

    static PolicyFrame.SightObservation capture(AIPlayer ai, double[] state) {
        var player = ai.getPlayer();
        var eye = player.getEyeLocation();
        var world = player.getWorld();
        long tick = Integer.toUnsignedLong(org.bukkit.Bukkit.getCurrentTick());
        int startX = eye.getBlockX() >> 4, startZ = eye.getBlockZ() >> 4;
        byte[] chunkCache = new byte[81];
        java.util.function.BiPredicate<Integer, Integer> chunkLoaded = (cx, cz) -> {
            int dx = cx - startX, dz = cz - startZ;
            if (dx >= -4 && dx <= 4 && dz >= -4 && dz <= 4) {
                int idx = (dx + 4) * 9 + (dz + 4);
                byte cached = chunkCache[idx];
                if (cached != 0) return cached > 0;
                boolean loaded = world.isChunkLoaded(cx, cz);
                chunkCache[idx] = (byte) (loaded ? 1 : -1);
                return loaded;
            }
            return world.isChunkLoaded(cx, cz);
        };
        var rays = new ArrayList<PolicyFrame.SightRay>(8);
        for (int ray = 0; ray < ANGLES.length; ray++) {
            if (ai.getWorkBudget().isExhausted()) {
                rays.add(new PolicyFrame.SightRay(ray, "BUDGET_UNKNOWN", -1, null));
                continue;
            }
            double radians = Math.toRadians(eye.getYaw() + ANGLES[ray]);
            double pitch = Math.toRadians(eye.getPitch());
            var direction = new Vector(-Math.sin(radians) * Math.cos(pitch), -Math.sin(pitch),
                    Math.cos(radians) * Math.cos(pitch));
            // Never ask the ray tracer to load an unseen chunk; fall back to the furthest loaded ring.
            int effectiveRange = effectiveRange(startX, startZ, eye.getX(), eye.getZ(),
                    direction.getX(), direction.getZ(), chunkLoaded);
            if (effectiveRange == 0) {
                rays.add(new PolicyFrame.SightRay(ray, "UNLOADED_UNKNOWN", -1, null));
                continue;
            }
            var hit = world.rayTraceBlocks(eye, direction, effectiveRange, FluidCollisionMode.ALWAYS, false);
            var block = hit == null ? null : hit.getHitBlock();
            if (block == null) {
                encode(state, ray, true, null, effectiveRange, false);
                rays.add(new PolicyFrame.SightRay(ray, "CLEAR", effectiveRange, null));
            } else {
                double distance = hit.getHitPosition().distance(eye.toVector());
                String material = block.getType().name();
                encode(state, ray, true, material, distance, block.getType().isSolid());
                rays.add(new PolicyFrame.SightRay(ray, "HIT", distance,
                        new PolicyFrame.BlockEvidence(material, world.getUID(), block.getX(), block.getY(), block.getZ(), tick)));
            }
        }
        return new PolicyFrame.SightObservation(world.getUID(), tick, eye.getX(), eye.getY(), eye.getZ(),
                eye.getYaw(), eye.getPitch(), rays);
    }

    static int effectiveRange(int startX, int startZ, double eyeX, double eyeZ,
                              double dirX, double dirZ,
                              java.util.function.BiPredicate<Integer, Integer> chunkLoaded) {
        for (int candidateRange : new int[]{RANGE, 32, DISTANCE_NORM}) {
            boolean loaded = true;
            int endX = ((int) Math.floor(eyeX + dirX * candidateRange)) >> 4;
            int endZ = ((int) Math.floor(eyeZ + dirZ * candidateRange)) >> 4;
            // The full bounding rectangle also covers tiny diagonal intersections between sample points.
            for (int x = Math.min(startX, endX); x <= Math.max(startX, endX) && loaded; x++)
                for (int z = Math.min(startZ, endZ); z <= Math.max(startZ, endZ); z++)
                    if (!chunkLoaded.test(x, z)) { loaded = false; break; }
            if (loaded) return candidateRange;
        }
        return 0;
    }

    static void encode(double[] state, int ray, boolean known, String material, double distance, boolean solid) {
        if (state.length != PolicyFrame.STATE_SIZE || ray < 0 || ray >= 8 || !Double.isFinite(distance)
                || distance < 0 || distance > RANGE + 1e-9
                || material != null && !material.matches("[A-Z][A-Z0-9_]{0,127}"))
            throw new IllegalArgumentException("invalid directional observation");
        int offset = 240 + ray * 20;
        Arrays.fill(state, offset, offset + 20, 0);
        if (!known) return;
        state[offset] = 1;
        state[offset + 1] = material == null ? 0 : 1;
        state[offset + 2] = Math.min(1, distance / (double) DISTANCE_NORM);
        state[offset + 3] = material != null && solid ? 1 : 0;
        if (material != null) state[offset + 4 + Math.floorMod(material.hashCode(), 16)] = 1;
    }
}
