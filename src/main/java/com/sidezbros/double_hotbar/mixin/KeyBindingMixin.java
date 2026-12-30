package com.sidezbros.double_hotbar.mixin;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * In 1.19.4, KeyBinding keeps a single binding per physical key (KEY_TO_BINDINGS.put),
 * so when this mod registers its modifier key with the default Left Ctrl it overwrites
 * vanilla's sprint key: the sprint binding stops receiving key events.
 * Replicate the newer multi-binding behaviour so every binding on the same key updates.
 */
@Mixin(KeyBinding.class)
public abstract class KeyBindingMixin {
    @Shadow @Final private static Map<String, KeyBinding> KEYS_BY_ID;
    @Shadow private InputUtil.Key boundKey;
    @Shadow private int timesPressed;
    @Shadow public abstract void setPressed(boolean pressed);

    @Unique
    private boolean quadHotbar$isBoundTo(InputUtil.Key key) {
        return this.boundKey.equals(key);
    }

    @Inject(method = "setKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void quadHotbar$setPressedForAll(InputUtil.Key key, boolean pressed, CallbackInfo ci) {
        for (KeyBinding binding : KEYS_BY_ID.values()) {
            KeyBindingMixin self = (KeyBindingMixin) (Object) binding;
            if (self.quadHotbar$isBoundTo(key)) {
                self.setPressed(pressed);
            }
        }
        ci.cancel();
    }

    @Inject(method = "onKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void quadHotbar$onPressedForAll(InputUtil.Key key, CallbackInfo ci) {
        for (KeyBinding binding : KEYS_BY_ID.values()) {
            KeyBindingMixin self = (KeyBindingMixin) (Object) binding;
            if (self.quadHotbar$isBoundTo(key)) {
                self.timesPressed++;
            }
        }
        ci.cancel();
    }
}
