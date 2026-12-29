package pinecamp;

import com.antaurora.vettura.client.radio.RadioWheel;
import com.antaurora.vettura.client.ui.HintStyle;
import com.antaurora.vettura.client.ui.HudLayout;
import com.antaurora.vettura.client.ui.KeyHint;
import com.antaurora.vettura.client.vehicle.VehicleActionWheel;
import com.antaurora.vettura.vehicle.RepairKitItem;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Renders the same crosshair badge as Vettura's own door prompt. */
@EventBusSubscriber(modid=suite.VetturaSuite.ID, value=Dist.CLIENT)
public final class NativeHint {
    private NativeHint() {}

    private static final Component DRAWER = Component.literal("打开抽屉");
    private static final Component LOCKER = Component.literal("打开吊柜");
    private static final Component BOX = Component.literal("打开抽盒");
    private static final Component STORAGE = Component.literal("存取物品");
    private static final Component PULL = Component.literal("拉开");
    private static final Component PUSH = Component.literal("推回");
    private static final Component SLEEP = Component.literal("睡觉");
    private static final Component PARK = Component.literal("请先停车");
    private static long lastFrame;
    private static float fade;
    private static boolean claimed;

    static Component label(int target, boolean parked, boolean open, boolean shift) {
        if (!parked) return PARK;
        if (target >= Furniture.DRAWERS) return SLEEP;
        if (shift) return open ? PUSH : PULL;
        if (open) return STORAGE;
        return target < Furniture.BASE ? DRAWER : target < Furniture.SHELF ? LOCKER : BOX;
    }

    static void draw(GuiGraphics g, Minecraft mc, int target, boolean parked, boolean open, KeyMapping key){
        draw(g,mc,target,parked,open,key,false);
    }
    // Called at HIGHEST in CROSSHAIR.Post before VehicleInteractionHint.render.
    static void draw(GuiGraphics g, Minecraft mc, int target, boolean parked, boolean open, KeyMapping actionKey, boolean twin) {
        if (target < 0 || target > Furniture.RIGHT_BED || mc.player == null || mc.screen != null ||
            mc.options.hideGui || HudLayout.promptsHidden() || VehicleActionWheel.open() || RadioWheel.open()) return;
        var hand = mc.player.getMainHandItem();
        if (hand.getItem() instanceof RepairKitItem) return;
        KeyMapping key = hand.isEmpty() && !mc.options.keyUse.isUnbound() ? mc.options.keyUse : actionKey;
        if (parked && (key == null || key.isUnbound())) return;
        var keys = parked ? List.of(KeyHint.of(key)) : List.<KeyHint>of();
        var text = label(twin && target>=6 && target<12 ? Furniture.BASE : target, parked, open, mc.player.isShiftKeyDown());
        long now = System.nanoTime();
        fade = Math.min(1f, fade + Math.max(0L, now-lastFrame) / (HintStyle.FADE_SECONDS * 1e9f));
        HintStyle.draw(g, keys, text, g.guiWidth()/2, g.guiHeight()/2, g.guiWidth(), fade);

        // Only claim a prompt slot that was visible and only for this layer.
        // This also clears any residual fade from a just-targeted door.
        HudLayout.apiHidePrompts(true);
        claimed = true;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finish(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.CROSSHAIR.equals(event.getName())) return;
        if (claimed) {
            HudLayout.apiHidePrompts(false);
            claimed = false;
        } else {
            fade = 0;
        }
        lastFrame = System.nanoTime();
    }
}
