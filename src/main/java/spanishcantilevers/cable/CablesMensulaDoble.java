package spanishcantilevers.cable;

import java.util.function.BiConsumer;

import de.mrjulsen.paw.item.CatenaryWireItem;
import de.mrjulsen.paw.item.CatenaryWireType;
import de.mrjulsen.wires.IWireType;
import de.mrjulsen.wires.WiresApi;
import de.mrjulsen.wires.block.IWireConnector;
import de.mrjulsen.wires.graph.data.node.BlockConnectorNodeData;
import de.mrjulsen.wires.graph.data.node.NodeData;
import de.mrjulsen.wires.item.IWireItemBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import spanishcantilevers.SpanishCantilevers;
import spanishcantilevers.block.MensulaBlock;
import spanishcantilevers.block.MensulaBlockEntity;
import spanishcantilevers.item.PerfilRigidoItem;
import spanishcantilevers.network.Aviso;

/**
 * El cable de catenaria de PNW en una mensula doble. Si se apunta al aislador de arriba de una de las dos
 * ({@link AisladoresDoble}, se resalta en amarillo), va a esa. Si no, segun la cara por la que se clica el bloque:
 * <ul>
 *   <li>una de las dos caras grandes de los lados: va a la mensula de ese lado de la via;</li>
 *   <li>la de arriba: va a las dos a la vez ({@link CatenariaBifurcada}: dos catenarias en un solo cable,
 *       para el tramo de antes de la bifurcacion, desde una mensula normal);</li>
 *   <li>abajo o un canto estrecho: no se tiende nada y sale un aviso en rojo.</li>
 * </ul>
 * La eleccion se guarda en los datos del punto de la bobina, como en la columna con aislador, y PNW nos la
 * devuelve al pedir el enganche. Los cables que empiezan o acaban en una doble se tienden con la catenaria
 * bifurcada (con una sola mensula a cada lado es igual que la de PNW).
 */
@Mod.EventBusSubscriber(modid = SpanishCantilevers.MOD_ID)
public final class CablesMensulaDoble {
    /** La bobina de PNW en modo catenaria, pero tendiendo la catenaria bifurcada. */
    private static final CatenaryWireItem ACTOR = new CatenaryWireItem() {
        @Override
        public IWireType getWireType(ItemStack stack) {
            return ModCables.BIFURCADA;
        }
    };

    private CablesMensulaDoble() {
    }

    /** La bobina de PNW en modo catenaria (el perfil rigido gasta metros a su manera: ese se deja como esta). */
    public static boolean esCatenaria(ItemStack stack) {
        return stack.getItem() instanceof IWireItemBase cable && !(stack.getItem() instanceof PerfilRigidoItem)
                && cable.getWireType(stack) instanceof CatenaryWireType;
    }

    /** Clic con la bobina en el aire: puede estar apuntando al aislador de una doble que queda fuera de su bloque. */
    @SubscribeEvent
    public static void alClicarAire(PlayerInteractEvent.RightClickItem event) {
        if (esCatenaria(event.getItemStack())) {
            AisladoresDoble.Apuntado apuntado = AisladoresDoble.apuntado(event.getEntity());
            if (apuntado != null) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
                tenderAlAislador(event.getLevel(), event.getEntity(), event.getHand(), apuntado);
            }
        }
    }

    /** El cable a la mensula del aislador apuntado. */
    private static void tenderAlAislador(Level level, Player jugador, InteractionHand mano, AisladoresDoble.Apuntado apuntado) {
        if (!level.isClientSide) {
            int cual = apuntado.cual();
            ACTOR.placeWire(level, jugador, mano, new BlockHitResult(apuntado.punto(), Direction.UP, apuntado.pos(), false),
                    (comunes, punto) -> punto.putInt(MensulaBlock.NBT_CUAL, cual));
        }
    }

    @SubscribeEvent
    public static void alClicar(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (!esCatenaria(stack)) {
            return;
        }
        // primero los aisladores de las dobles: dicen claramente a cual va
        AisladoresDoble.Apuntado apuntado = AisladoresDoble.apuntado(event.getEntity());
        if (apuntado != null) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            tenderAlAislador(event.getLevel(), event.getEntity(), event.getHand(), apuntado);
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        BiConsumer<CompoundTag, CompoundTag> datos = null;
        if (state.getBlock() instanceof MensulaBlock && level.getBlockEntity(pos) instanceof MensulaBlockEntity be && be.doble()) {
            Direction cara = event.getHitVec().getDirection();
            Integer cual = cara == Direction.UP ? Integer.valueOf(MensulaBlock.AMBAS) : MensulaBlock.cualPorCara(state, be, cara);
            if (cual == null) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
                if (event.getEntity() instanceof ServerPlayer jugador) {
                    Aviso.enviar(jugador, "aviso.spanishcantilevers.mensula_doble_lado");
                }
                return;
            }
            datos = (comunes, punto) -> punto.putInt(MensulaBlock.NBT_CUAL, cual);
        } else if (!(state.getBlock() instanceof IWireConnector) || !vieneDeDoble(level, stack)) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (!level.isClientSide) {
            ACTOR.placeWire(level, event.getEntity(), event.getHand(), event.getHitVec(), datos);
        }
    }

    private static boolean esDoble(Level level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof MensulaBlock
                && level.getBlockEntity(pos) instanceof MensulaBlockEntity be && be.doble();
    }

    /** Si el punto que la bobina tiene apuntado (el primer clic) es una mensula doble. */
    private static boolean vieneDeDoble(Level level, ItemStack stack) {
        CompoundTag nbt = stack.getTag();
        if (nbt == null) {
            return false;
        }
        ListTag puntos = nbt.getCompound(IWireItemBase.NBT_ROOT).getList(IWireItemBase.NBT_POINTS, Tag.TAG_COMPOUND);
        if (puntos.isEmpty()) {
            return false;
        }
        NodeData punto = WiresApi.NODE_DATA_REGISTRY.load(puntos.getCompound(puntos.size() - 1));
        return punto instanceof BlockConnectorNodeData bloque && esDoble(level, bloque.getPos());
    }
}
