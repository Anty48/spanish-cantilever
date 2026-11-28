package spanishcantilevers.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import spanishcantilevers.SpanishCantilevers;
import spanishcantilevers.block.MensulaBlock;
import spanishcantilevers.block.MensulaBlockEntity;
import spanishcantilevers.cable.AisladoresDoble;
import spanishcantilevers.cable.CablesMensulaDoble;

/**
 * Con la bobina de catenaria en la mano, resalta en amarillo el aislador (o los dos) de la mensula doble a la que
 * iria el cable con un clic: el apuntado ({@link AisladoresDoble}) o, si se mira la doble, los de su cara (la de
 * arriba: los dos; una lateral: el de ese lado).
 */
@Mod.EventBusSubscriber(modid = SpanishCantilevers.MOD_ID, value = Dist.CLIENT)
public final class ResaltarAisladores {
    private static final float R = 1f, G = 0.85f, B = 0.1f, A = 1f;

    /** Las cajas a resaltar este tick (en el mundo). */
    private static List<AABB> cajas = List.of();
    /** Si apunta directamente a un aislador (entonces no se dibuja el contorno del bloque de detras). */
    private static boolean aislador;

    private ResaltarAisladores() {
    }

    @SubscribeEvent
    public static void alTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer jugador = mc.player;
        cajas = List.of();
        aislador = false;
        if (jugador == null || mc.level == null || (!CablesMensulaDoble.esCatenaria(jugador.getItemInHand(InteractionHand.MAIN_HAND))
                && !CablesMensulaDoble.esCatenaria(jugador.getItemInHand(InteractionHand.OFF_HAND)))) {
            return;
        }
        Level level = mc.level;
        AisladoresDoble.Apuntado apuntado = AisladoresDoble.apuntado(jugador);
        if (apuntado != null) {
            cajas = List.of(AisladoresDoble.caja(level, apuntado.pos(), level.getBlockState(apuntado.pos()), apuntado.cual()));
            aislador = true;
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != BlockHitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MensulaBlock) || !(level.getBlockEntity(pos) instanceof MensulaBlockEntity be) || !be.doble()) {
            return;
        }
        List<AABB> lista = new ArrayList<>();
        if (hit.getDirection() == Direction.UP) {
            lista.add(AisladoresDoble.caja(level, pos, state, 0));
            lista.add(AisladoresDoble.caja(level, pos, state, 1));
        } else {
            Integer cual = MensulaBlock.cualPorCara(state, be, hit.getDirection());
            if (cual != null) {
                lista.add(AisladoresDoble.caja(level, pos, state, cual));
            }
        }
        cajas = lista;
    }

    /** Apuntando a un aislador, el contorno del bloque de detras confundiria: no se dibuja. */
    @SubscribeEvent
    public static void alResaltarBloque(RenderHighlightEvent.Block event) {
        if (aislador) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void alDibujar(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || cajas.isEmpty()) {
            return;
        }
        Vec3 camara = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer vc = buffer.getBuffer(RenderType.lines());
        for (AABB caja : cajas) {
            LevelRenderer.renderLineBox(pose, vc, caja.move(-camara.x, -camara.y, -camara.z), R, G, B, A);
        }
        buffer.endBatch(RenderType.lines());
    }
}
