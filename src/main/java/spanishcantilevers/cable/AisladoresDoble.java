package spanishcantilevers.cable;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import spanishcantilevers.block.MensulaBlock;
import spanishcantilevers.block.MensulaBlockEntity;
import spanishcantilevers.geometry.Colocacion;
import spanishcantilevers.geometry.MensulaLayout;
import spanishcantilevers.geometry.PiezasDatos;

/**
 * Los aisladores de arriba de una mensula doble se pueden apuntar con la bobina de catenaria (como en PNW, donde
 * se escoge la mensula clicando en ella): el cable va a la mensula de ese aislador. Como el aislador puede
 * quedar fuera del bloque (con anchura 2 o mas), no es parte de su forma: se busca con un rayo propio, igual en
 * el cliente (para resaltarlo) y en el servidor (para tender el cable).
 */
public final class AisladoresDoble {
    /** Margen (px) alrededor del aislador, para que sea facil de apuntar. */
    private static final float MARGEN = 1f;
    /** Lo mas lejos (bloques) que puede quedar un aislador del bloque de su mensula. */
    private static final int LEJOS = 4;

    /**
     * Un aislador apuntado.
     *
     * @param pos   el bloque de la mensula doble
     * @param cual  0 = la que ya estaba, 1 = la que se anadio
     * @param punto donde lo toca el rayo
     */
    public record Apuntado(BlockPos pos, int cual, Vec3 punto) {
    }

    private AisladoresDoble() {
    }

    public static boolean esDoble(Level level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof MensulaBlock && level.getBlockEntity(pos) instanceof MensulaBlockEntity be
                && be.doble();
    }

    /** La caja (en el mundo) del aislador de arriba de una de las dos mensulas de una doble. */
    public static AABB caja(Level level, BlockPos pos, BlockState state, int cual) {
        MensulaLayout.Resultado r = ((MensulaBlock) state.getBlock()).layout(level, pos, state, cual);
        Matrix4f aBloque = MensulaBlock.mensulaABloque(state);
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Colocacion c : r.piezas()) {
            float[] pMin, pMax;
            if (c.pieza().equals(PiezasDatos.AISLADOR_HORIZONTAL.ID)) {
                pMin = PiezasDatos.AISLADOR_HORIZONTAL.MIN;
                pMax = PiezasDatos.AISLADOR_HORIZONTAL.MAX;
            } else if (c.pieza().equals(PiezasDatos.AISLADOR_VERTICAL.ID)) {
                pMin = PiezasDatos.AISLADOR_VERTICAL.MIN;
                pMax = PiezasDatos.AISLADOR_VERTICAL.MAX;
            } else {
                continue;
            }
            for (int i = 0; i < 8; i++) {
                Vector3f p = new Vector3f((i & 1) == 0 ? pMin[0] : pMax[0], (i & 2) == 0 ? pMin[1] : pMax[1],
                        (i & 4) == 0 ? pMin[2] : pMax[2]);
                aBloque.transformPosition(c.matriz().transformPosition(p));
                for (int k = 0; k < 3; k++) {
                    min[k] = Math.min(min[k], p.get(k));
                    max[k] = Math.max(max[k], p.get(k));
                }
            }
        }
        if (min[0] > max[0]) {
            // sin pieza de aislador (no deberia pasar): una caja alrededor del sustentador
            Vector3f s = aBloque.transformPosition(new Vector3f(r.sustentador()));
            min = new float[]{s.x - 2 / 16f, s.y - 4 / 16f, s.z - 2 / 16f};
            max = new float[]{s.x + 2 / 16f, s.y, s.z + 2 / 16f};
        }
        return new AABB(min[0], min[1], min[2], max[0], max[1], max[2]).inflate(MARGEN / 16f)
                .move(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * El aislador de una doble que apunta el jugador, si lo hay. Cuenta si el rayo lo toca antes que el bloque
     * que mira; si mira una doble, sus aisladores van primero aunque queden dentro del bloque.
     */
    @Nullable
    public static Apuntado apuntado(Player player) {
        Level level = player.level();
        Vec3 ojo = player.getEyePosition();
        Vec3 hasta = ojo.add(player.getViewVector(1f).scale(player.blockInteractionRange()));
        BlockHitResult bloque = level.clip(new ClipContext(ojo, hasta, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double limite = Double.MAX_VALUE;
        if (bloque.getType() != HitResult.Type.MISS && !esDoble(level, bloque.getBlockPos(), level.getBlockState(bloque.getBlockPos()))) {
            limite = bloque.getLocation().distanceToSqr(ojo) + 1e-4;
        }
        AABB zona = new AABB(ojo, hasta).inflate(LEJOS);
        Apuntado mejor = null;
        double mejorDistancia = limite;
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(zona.minX), Mth.floor(zona.minY), Mth.floor(zona.minZ),
                Mth.floor(zona.maxX), Mth.floor(zona.maxY), Mth.floor(zona.maxZ))) {
            BlockState state = level.getBlockState(p);
            if (!(state.getBlock() instanceof MensulaBlock) || !esDoble(level, p, state)) {
                continue;
            }
            BlockPos fijo = p.immutable();
            for (int cual = 0; cual < 2; cual++) {
                var toque = caja(level, fijo, state, cual).clip(ojo, hasta);
                if (toque.isPresent() && toque.get().distanceToSqr(ojo) < mejorDistancia) {
                    mejorDistancia = toque.get().distanceToSqr(ojo);
                    mejor = new Apuntado(fijo, cual, toque.get());
                }
            }
        }
        return mejor;
    }
}
