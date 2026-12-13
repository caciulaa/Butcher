package com.butcher.mixin;

import com.butcher.render.BlurClaim;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops a second request for the HUD blur taking the game down with it. From SkyMaxx (Rachie), with permission.
 *
 * <p>{@code GuiRenderState.blurBeforeThisStratum} throws "Can only blur once per frame" on its second call, out of
 * the middle of the render loop. A cutscene that blurs (the Wiki Tiki's totem) and a vanilla screen that dims its
 * background can both want it in one frame - a menu opened while the cutscene fades out. So once one of ours has
 * blurred this frame ({@link BlurClaim}), a second blur is dropped rather than thrown. A collision between two other
 * mods is still theirs: the claim was never taken.
 */
@Mixin(GuiRenderState.class)
public class GuiRenderStateBlurMixin {

    /** The frame boundary: reset runs once a frame, right before the HUD is extracted. */
    @Inject(method = "reset", at = @At("HEAD"))
    private void butcher$newFrame(CallbackInfo ci) {
        BlurClaim.release();
    }

    @Inject(method = "blurBeforeThisStratum", at = @At("HEAD"), cancellable = true)
    private void butcher$onlyBlurOnce(CallbackInfo ci) {
        if (BlurClaim.claimed()) ci.cancel();
    }
}
