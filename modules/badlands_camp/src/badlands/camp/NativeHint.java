package badlands.camp;

import com.antaurora.vettura.client.radio.RadioWheel;
import com.antaurora.vettura.client.ui.HintStyle;
import com.antaurora.vettura.client.ui.HudLayout;
import com.antaurora.vettura.client.ui.KeyHint;
import com.antaurora.vettura.client.vehicle.VehicleActionWheel;
import java.util.List;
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

    private static final Component LOCK = Component.literal("车门已锁");
    private static final Component PARK = Component.literal("请先停车");
    private static long lastFrame;
    private static float fade;
    private static boolean claimed;

    static void draw(GuiGraphics g,Minecraft mc,Cabin.Pick pick) {
        if(mc.player==null || mc.screen!=null || mc.options.hideGui || HudLayout.promptsHidden()
                || VehicleActionWheel.open() || RadioWheel.open() || mc.options.keyUse.isUnbound())return;
        var v=pick.vehicle();
        boolean parked=Cabin.parked(v), allowed=Cabin.allowed(mc.player,v);
        var t=Tent.of(v.entity());
        boolean busy=t.busy(v.entity());
        var keys = parked && allowed && !busy ? List.of(KeyHint.of(mc.options.keyUse)) : List.<KeyHint>of();
        String label=pick.action().label;
        if(busy)label=t.moving()==Tent.FRAME ? (t.folded()?"正在收起帐篷":"正在展开帐篷")
                                            : (t.closed()?"正在拉上布帘":"正在拉开布帘");
        var text = !allowed ? LOCK : !parked ? PARK : Component.literal(label);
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
