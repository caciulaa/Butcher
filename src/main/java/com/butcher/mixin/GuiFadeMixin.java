package com.butcher.mixin;

import com.butcher.ButcherClient;
import com.butcher.render.HudFade;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Where the HUD fade ({@link HudFade}) is on: from the moment the frame's GUI extractor exists
 * until the overlay and screen are drawn - so the whole HUD pass, and also what mods draw just
 * around it. SkyHanni draws its overlays there (MixinGui_GameRenderer: before and after the
 * {@code Hud.extractRenderState} call), outside the HUD pass, which is why fading only inside it
 * left them up. Screens, menus and toasts come after the window and are never faded.
 *
 * Our cutscenes are drawn right where the window closes, with the fade off, on a stratum of
 * their own - after the HUD, before any screen. 0.2.37 drew them inside the pass as HUD elements,
 * and they played their sounds and showed nothing.
 *
 * They are drawn on the Gui's own extractor, taken as it is made - not on the one the HUD pass is
 * handed. In the plain game those are one object; where something draws the HUD into a buffer of
 * its own they are not, and a cutscene drawn on the HUD's went the way of the HUD (0.4.3 and before).
 *
 * 26.2's order in {@code Gui.extractRenderState(DeltaTracker, boolean, boolean)}, read with javap:
 * new GuiGraphicsExtractor, Hud.extractRenderState, then {@code this.overlay}, then the screen.
 */
@Mixin(Gui.class)
public class GuiFadeMixin {

    private static final String EXTRACT = "extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V";

    @Inject(method = EXTRACT, at = @At("HEAD"))
    private void butcher$reset(DeltaTracker delta, boolean a, boolean b, CallbackInfo ci) {
        HudFade.end();
        HudFade.frame(null, null);
        HudFade.own(null);
    }

    /**
     * The Gui's own extractor, as it is stored: what our cutscenes are drawn on. Not the one the HUD pass is handed
     * (HudFadeMixin keeps that too, as the fallback) - see {@link HudFade#own}. Asks for nothing: where it cannot be
     * taken, the fallback is what there was before.
     */
    @ModifyVariable(method = EXTRACT, at = @At("STORE"), ordinal = 0, require = 0)
    private GuiGraphicsExtractor butcher$own(GuiGraphicsExtractor graphics) {
        HudFade.own(graphics);
        return graphics;
    }

    @Inject(method = EXTRACT, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;<init>(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/renderer/state/gui/GuiRenderState;II)V",
            shift = At.Shift.AFTER))
    private void butcher$beginFade(DeltaTracker delta, boolean a, boolean b, CallbackInfo ci) {
        float alpha = ButcherClient.hudAlpha();
        if (alpha < 0.996f) HudFade.begin(alpha);
    }

    @Inject(method = EXTRACT, at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/gui/Gui;overlay:Lnet/minecraft/client/gui/screens/Overlay;",
            opcode = org.objectweb.asm.Opcodes.GETFIELD, ordinal = 0))
    private void butcher$endFadeAndDrawOurs(DeltaTracker delta, boolean a, boolean b, CallbackInfo ci) {
        HudFade.end();
        GuiGraphicsExtractor hud = HudFade.graphics();
        // On an extractor that writes to the screen's own render state (HudFade.canvas) - never simply the one the HUD
        // pass was handed. As before, only while the level is drawn (a): that is when the HUD pass runs in the plain game.
        GuiGraphicsExtractor ours = a || hud != null ? HudFade.canvas((Gui) (Object) this) : null;
        if (ours != null) {
            ButcherClient.noteCanvas(HudFade.canvasHow, hud);
            // And untouched, whatever the fade is doing: nothing of ours is ever the HUD's to fade.
            HudFade.untouched(() -> ButcherClient.drawOwnHud(ours, HudFade.delta() != null ? HudFade.delta() : delta));
        }
        HudFade.frame(null, null);
        HudFade.own(null);
    }
}
