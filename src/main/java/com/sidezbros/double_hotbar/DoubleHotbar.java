package com.sidezbros.double_hotbar;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.platform.InputConstants;

import java.time.Instant;

public class DoubleHotbar implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("double_hotbar");

	// --- Quad mode core state ---
	/** Virtual slot 0~17: 0~8 means bottom-left is real hotbar, 9~17 means bottom-right is real hotbar */
	public static int extendedHotbarSlot = 0;
	/** true means left side (0~8) is the current player hotbar, false means right side (27~35) is the hotbar */
	public static boolean leftIsRealHotbar = true;

	// Cooldown to prevent rapid cross-border swap from scrolling
	private static long lastBorderSwapTime = 0;
	private static final long BORDER_SWAP_COOLDOWN = 250; // milliseconds

	// --- Quad column display mapping (new swap logic) ---
	public static final int BAR_TOP_LEFT = 0;
	public static final int BAR_TOP_RIGHT = 1;
	public static final int BAR_BOTTOM_LEFT = 2;
	public static final int BAR_BOTTOM_RIGHT = 3;

	/**
	 * Inventory row start index displayed by each bar (0, 9, 18, 27), order: TL, TR, BL, BR.
	 * Invariant: a permutation of {0,9,18,27}, and the bottom bar on the active (real) side always shows 0.
	 * When legacy swap method is enabled the mapping is fixed and this array is not used for display.
	 */
	private static final int[] barRowStarts = {18, 9, 0, 27};

	// --- Original mod retained fields ---
	private static KeyMapping keyBinding;
	private static KeyMapping modifierKeyBinding;
	private boolean[] hotbarKeys = new boolean[10];
	private boolean[] quadCtrlState = new boolean[9];
	// Records whether the last number-key press actually succeeded and its selected virtual slot (for new ctrl+number double-tap)
	private final boolean[] quadLastSelectOk = new boolean[9];
	private final int[] quadLastSelectedSlot = new int[9];
	private long[] timer = new long[10];
	private boolean alreadySwapped = false;
	// --- New fields ---
	private boolean ctrlWhenRPressed = false;  // Records whether Ctrl was held when R was pressed

	public static final Identifier WOOSH_SOUND_ID = Identifier.fromNamespaceAndPath("double_hotbar", "woosh");
	private static final KeyMapping.Category KEYBIND_CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("double_hotbar", "keybinds"));
	public static SoundEvent WOOSH_SOUND_EVENT = SoundEvent.createVariableRangeEvent(WOOSH_SOUND_ID);

	@Override
	public void onInitializeClient() {
		DHModConfig.init();
		Registry.register(BuiltInRegistries.SOUND_EVENT, WOOSH_SOUND_ID, WOOSH_SOUND_EVENT);

		modifierKeyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.double_hotbar.modifier", InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_LEFT_CONTROL, KEYBIND_CATEGORY));

		keyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.double_hotbar.swap", InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_R, KEYBIND_CATEGORY));

		// Process key presses each tick (scroll logic moved to MouseMixin)
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (DHModConfig.INSTANCE.disableMod) return;
			if (client.player == null) return;
			// Spectator mode uses vanilla spectator menu/fly speed and cannot modify inventory: let vanilla handle everything
			if (client.player.isSpectator()) return;
			// Keep the dynamic display mapping in sync with the legacy fixed mapping when legacy mode is on
			if (DHModConfig.INSTANCE.legacySwapMethod) syncBarRowStartsToLegacy();
			if (DHModConfig.INSTANCE.quadHotbar) {
				// ========== Quad mode ==========
				if (DHModConfig.INSTANCE.holdToSwap) {
					boolean ctrlDown = modifierKeyBinding.isDown();
					if (keyBinding.isDown() != this.hotbarKeys[9]) {
						this.hotbarKeys[9] = keyBinding.isDown();
						if (keyBinding.isDown()) {
							timer[9] = Instant.now().toEpochMilli();
							ctrlWhenRPressed = ctrlDown;   // Record Ctrl state on press
						} else {
							if (Instant.now().toEpochMilli() - timer[9] < DHModConfig.INSTANCE.holdTime) {
								// Short press
								if (ctrlWhenRPressed) {
									performCtrlShortSwap();
								} else {
									if (DHModConfig.INSTANCE.holdToSwapBar) {
										swapSelectedSlotWithAbove();
									} else {
										onSwapKeyPressed();
									}
								}
							} else {
								this.alreadySwapped = false;
							}
						}
					}
					if (!this.alreadySwapped && keyBinding.isDown()
							&& Instant.now().toEpochMilli() - timer[9] > DHModConfig.INSTANCE.holdTime) {
						// Long press
						if (ctrlWhenRPressed) {
							performCtrlLongSwap();
						} else {
							if (DHModConfig.INSTANCE.holdToSwapBar) {
								onSwapKeyPressed();
							} else {
								swapSelectedSlotWithAbove();
							}
						}
						this.alreadySwapped = true;
					}
				} else {
					while (keyBinding.consumeClick()) {
						boolean ctrlDown = modifierKeyBinding.isDown();
						if (ctrlDown) {
							performCtrlShortSwap();
						} else {
							onSwapKeyPressed();
						}
					}
				}
				// Double-tap number keys (quad mode uses selectSlot with double-click swap)
				handleQuadHotbarKeybinds(client);
				// Sync external selectedSlot changes (server/other mods)
				if (client.player != null) {
					int realSlot = client.player.getInventory().getSelectedSlot();
					int expectedSlot = extendedHotbarSlot % 9;
					if (realSlot != expectedSlot) {
						// External change to selected slot, update virtual slot (keep current left/right side, no swap)
						extendedHotbarSlot = (leftIsRealHotbar ? 0 : 9) + realSlot;
					}
				}
			} else {
				// ========== Double-row mode (original logic, fully restored) ==========
				if (DHModConfig.INSTANCE.holdToSwap) {
					if (keyBinding.isDown() != this.hotbarKeys[9]) {
						this.hotbarKeys[9] = keyBinding.isDown();
						if (keyBinding.isDown()) {
							timer[9] = Instant.now().toEpochMilli();
						} else {
							if (Instant.now().toEpochMilli() - timer[9] < DHModConfig.INSTANCE.holdTime) {
								this.swapStack(client.player, !DHModConfig.INSTANCE.holdToSwapBar, client.player.getInventory().getSelectedSlot());
							} else {
								this.alreadySwapped = false;
							}
						}
					}
					if (!this.alreadySwapped && keyBinding.isDown()
							&& Instant.now().toEpochMilli() - timer[9] > DHModConfig.INSTANCE.holdTime) {
						this.swapStack(client.player, DHModConfig.INSTANCE.holdToSwapBar, client.player.getInventory().getSelectedSlot());
						this.alreadySwapped = true;
					}
				} else {
					while (keyBinding.consumeClick()) {
						this.swapStack(client.player, true, 0);
					}
				}
				if (isCreativeHotbarSaveLoad(client)) {
					// Creative mode C/X + number keys save/load hotbars in vanilla; yield double-tap swap to vanilla
					suppressHotbarKeyHandling(client);
				} else if (DHModConfig.INSTANCE.allowDoubleTap) {
					for (int i = 0; i < 9; i++) {
						if (client.options.keyHotbarSlots[i].isDown() != this.hotbarKeys[i]) {
							this.hotbarKeys[i] = client.options.keyHotbarSlots[i].isDown();
							if (client.options.keyHotbarSlots[i].isDown()) {
								if (Instant.now().toEpochMilli() - timer[i] < DHModConfig.INSTANCE.doubleTapWindow) {
									this.swapStack(client.player, false, i);
									timer[i] = 0;
								} else {
									timer[i] = Instant.now().toEpochMilli();
								}
							}
						}
					}
				}
			}
		});
	}

	// ==================== Double-row mode swap (original logic) ====================
	public void swapStack(Player player, boolean fullRow, int slot) {
		@SuppressWarnings("resource")
		MultiPlayerGameMode interactionManager = Minecraft.getInstance().gameMode;
		int inventoryRow = DHModConfig.INSTANCE.inventoryRow * 9;
		boolean playSound = false;

		if (interactionManager == null || player == null || player.isSpectator() || DHModConfig.INSTANCE.disableMod) {
			return;
		}

		if (fullRow) {
			for (int i = 0; i < 9; i++) {
				if(!player.getInventory().getItem(i).equals(player.getInventory().getItem(inventoryRow + i))) {
					interactionManager.handleContainerInput(player.containerMenu.containerId, inventoryRow + i, i, ContainerInput.SWAP, player);
					playSound = true;
				}
			}
		} else if(!player.getInventory().getItem(slot).equals(player.getInventory().getItem(inventoryRow + slot))) {
			interactionManager.handleContainerInput(player.containerMenu.containerId, inventoryRow + slot, slot, ContainerInput.SWAP, player);
			playSound = true;
		}

		if (playSound) {
			player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
		}
	}

	// ==================== Core swap logic ====================

	/**
	 * Called by scroll event (in MouseMixin).
	 * @param amount scroll amount: positive = up, negative = down
	 */
	public static void onMouseScroll(double amount) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.player.isSpectator() || DHModConfig.INSTANCE.disableMod || !DHModConfig.INSTANCE.quadHotbar) return;

		int oldSlot = extendedHotbarSlot;
		// Scroll up increases slot, scroll down decreases slot
		int newSlot = oldSlot - (int) Math.signum(amount);
		if (newSlot < 0) newSlot = 17;
		if (newSlot > 17) newSlot = 0;

		boolean oldLeft = oldSlot < 9;
		boolean newLeft = newSlot < 9;

		// Cross-border requires full row swap
		if (oldLeft != newLeft) {
			long now = System.currentTimeMillis();
			if (now - lastBorderSwapTime < BORDER_SWAP_COOLDOWN) {
				// In cooldown: ignore this scroll, keep slot unchanged
				return;
			}
			// Switch active side across the border (legacy: always swaps 0-8 with 27-35; new logic: swaps with the row shown in the target bottom bar)
			switchActiveSide(newLeft);
			lastBorderSwapTime = now;
		}

		extendedHotbarSlot = newSlot;
		// Sync vanilla selectedSlot
		client.player.getInventory().setSelectedSlot(newSlot % 9);
	}

	/**
	 * Called on R key press, performs quad swap based on current hotbar position.
	 */
	private static void onSwapKeyPressed() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.player.isSpectator()) return;

		if (DHModConfig.INSTANCE.legacySwapMethod) {
			// Legacy logic: physically swap both columns
			if (leftIsRealHotbar) {
				// Left real: swap bottom-left(0~8) ↔ top-left(18~26), simultaneously bottom-right(27~35) ↔ top-right(9~17)
				swapTwoEntireRows(0, 18);
				swapTwoEntireRows(27, 9);
			} else {
				// Right real: swap bottom-right(0~8) ↔ top-right(9~17), simultaneously bottom-left(27~35) ↔ top-left(18~26)
				swapTwoEntireRows(0, 9);
				swapTwoEntireRows(27, 18);
			}
		} else {
			// New logic: only the active column is physically swapped; the inactive column is visually flipped (no item movement, no click packets)
			swapTwoEntireRows(0, barRowStarts[activeTopBar()]);
			flipInactiveColumnDisplay();
		}
		if (client.player != null) {
			client.player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
		}
	}

	/**
	 * Quad mode: long-press R swaps the currently selected slot with the slot above it.
	 * Target is the row currently displayed in the bar above the active column
	 * (legacy: left 18~26 / right 9~17; new logic: follows the dynamic display mapping).
	 */
	private void swapSelectedSlotWithAbove() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return;
		int selected = extendedHotbarSlot % 9;
		int sourceSlot = selected;
		int targetSlot = getBarRowStart(activeTopBar()) + selected;
		swapSlots(sourceSlot, targetSlot);
		client.player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
	}

	/**
	 * Ctrl + short press R: swap only the real hotbar row with the row above the active column
	 */
	private void performCtrlShortSwap() {
		swapTwoEntireRows(0, getBarRowStart(activeTopBar()));
		if (Minecraft.getInstance().player != null) {
			Minecraft.getInstance().player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
		}
	}

	/**
	 * Ctrl + long press R: swap the two rows of the inactive column.
	 * Legacy: physically swaps the two internal backpack rows.
	 * New logic: only flips the display mapping of the inactive column (no item movement, no click packets).
	 */
	private void performCtrlLongSwap() {
		if (DHModConfig.INSTANCE.legacySwapMethod) {
			swapTwoEntireRows(getBarRowStart(inactiveBottomBar()), getBarRowStart(inactiveTopBar()));
		} else {
			flipInactiveColumnDisplay();
		}
		if (Minecraft.getInstance().player != null) {
			Minecraft.getInstance().player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
		}
	}

	/** Visually flip the top/bottom bars of the inactive column only (no item movement, no click packets) */
	private static void flipInactiveColumnDisplay() {
		int inactiveTop = inactiveTopBar();
		int inactiveBottom = inactiveBottomBar();
		int tmp = barRowStarts[inactiveTop];
		barRowStarts[inactiveTop] = barRowStarts[inactiveBottom];
		barRowStarts[inactiveBottom] = tmp;
	}

	// ==================== Quad display mapping & cross-side switching ====================

	/**
	 * Get the inventory row start index (0/9/18/27) currently displayed by the given bar.
	 * Under legacy swap method returns the legacy fixed mapping; otherwise the dynamic mapping.
	 */
	public static int getBarRowStart(int bar) {
		if (DHModConfig.INSTANCE.legacySwapMethod) {
			switch (bar) {
				case BAR_TOP_LEFT:
					return 18;
				case BAR_TOP_RIGHT:
					return 9;
				case BAR_BOTTOM_LEFT:
					return leftIsRealHotbar ? 0 : 27;
				default:
					return leftIsRealHotbar ? 27 : 0;
			}
		}
		return barRowStarts[bar];
	}

	/** Bar directly above the active (real) bottom bar */
	private static int activeTopBar() {
		return leftIsRealHotbar ? BAR_TOP_LEFT : BAR_TOP_RIGHT;
	}

	/** Top bar of the inactive column */
	private static int inactiveTopBar() {
		return leftIsRealHotbar ? BAR_TOP_RIGHT : BAR_TOP_LEFT;
	}

	/** Bottom bar of the inactive column */
	private static int inactiveBottomBar() {
		return leftIsRealHotbar ? BAR_BOTTOM_RIGHT : BAR_BOTTOM_LEFT;
	}

	/** Sync the dynamic mapping to the legacy fixed mapping (keeps state consistent when switching settings at runtime) */
	private static void syncBarRowStartsToLegacy() {
		barRowStarts[BAR_TOP_LEFT] = 18;
		barRowStarts[BAR_TOP_RIGHT] = 9;
		barRowStarts[BAR_BOTTOM_LEFT] = leftIsRealHotbar ? 0 : 27;
		barRowStarts[BAR_BOTTOM_RIGHT] = leftIsRealHotbar ? 27 : 0;
	}

	/**
	 * Switch the active side across the left/right border.
	 * Legacy: always swaps rows 0~8 and 27~35.
	 * New logic: swaps 0~8 with the row currently displayed in the bottom bar that is about to become active,
	 * and swaps the left/right bottom display mappings so visuals stay continuous while the active bottom bar is always the real hotbar 0~8.
	 */
	private static void switchActiveSide(boolean newLeft) {
		if (DHModConfig.INSTANCE.legacySwapMethod) {
			swapTwoEntireRows(0, 27);
			leftIsRealHotbar = newLeft;
			syncBarRowStartsToLegacy();
		} else {
			int newActiveBottom = newLeft ? BAR_BOTTOM_LEFT : BAR_BOTTOM_RIGHT;
			int rowToBecomeHotbar = barRowStarts[newActiveBottom];
			if (rowToBecomeHotbar != 0) {
				swapTwoEntireRows(0, rowToBecomeHotbar);
			}
			int tmp = barRowStarts[BAR_BOTTOM_LEFT];
			barRowStarts[BAR_BOTTOM_LEFT] = barRowStarts[BAR_BOTTOM_RIGHT];
			barRowStarts[BAR_BOTTOM_RIGHT] = tmp;
			leftIsRealHotbar = newLeft;
		}
	}

	/**
	 * Whether the vanilla creative "save/load hotbar" key combo is active:
	 * creative mode, no screen open, and holding the save or load activator key.
	 */
	public static boolean isCreativeHotbarSaveLoad(Minecraft client) {
		if (client.player == null || client.screen != null || !client.player.isCreative()) return false;
		return client.options.keySaveHotbarActivator.isDown() || client.options.keyLoadHotbarActivator.isDown();
	}

	/**
	 * Sync number-key edge state without triggering mod logic while vanilla handles the keys,
	 * and reset timers so a stale double-tap cannot fire later.
	 */
	private void suppressHotbarKeyHandling(Minecraft client) {
		boolean ctrlDown = modifierKeyBinding.isDown();
		for (int i = 0; i < 9; i++) {
			boolean pressed = client.options.keyHotbarSlots[i].isDown();
			if (pressed != hotbarKeys[i]) {
				hotbarKeys[i] = pressed;
				timer[i] = 0;
				quadCtrlState[i] = ctrlDown;
				quadLastSelectOk[i] = false;
			}
		}
	}

	private void handleQuadHotbarKeybinds(Minecraft client) {
		if (client.player == null) return;
		// Creative mode C(save)/X(load) + number keys is vanilla's hotbar save/load feature: yield to vanilla,
		// otherwise crossing sides would swap rows 0~8 and 27~35 and save/load the wrong row.
		if (isCreativeHotbarSaveLoad(client)) {
			suppressHotbarKeyHandling(client);
			return;
		}
		boolean ctrlDown = modifierKeyBinding.isDown();

		for (int i = 0; i < 9; i++) {
			boolean isPressed = client.options.keyHotbarSlots[i].isDown();
			if (isPressed != hotbarKeys[i]) {
				hotbarKeys[i] = isPressed;
				if (isPressed) {
					long now = Instant.now().toEpochMilli();
					boolean doubleTap = DHModConfig.INSTANCE.allowDoubleTap
							&& now - timer[i] < DHModConfig.INSTANCE.doubleTapWindow
							&& ctrlDown == quadCtrlState[i];
					boolean handled = false;

					if (doubleTap && !DHModConfig.INSTANCE.legacyNumberKeys && ctrlDown) {
						// New number-key logic: modifier+number double-tap directly swaps slot i of the target bar
						// (the previously inactive bar the first press pointed to) with the slot directly above it
						if (quadLastSelectOk[i] && extendedHotbarSlot == quadLastSelectedSlot[i]
								&& extendedHotbarSlot % 9 == i) {
							swapSelectedSlotWithAbove();
							handled = true;
						}
					}

					if (!handled) {
						// If the first press was blocked by cross-side cooldown, treat the second press as a single-press retry
						boolean doubleClick = doubleTap
								&& (DHModConfig.INSTANCE.legacyNumberKeys || !ctrlDown);
						boolean ok = selectSlot(i, ctrlDown, doubleClick);
						quadLastSelectOk[i] = ok;
						quadLastSelectedSlot[i] = extendedHotbarSlot;
					} else {
						quadLastSelectOk[i] = true;
						quadLastSelectedSlot[i] = extendedHotbarSlot;
					}

					timer[i] = handled ? 0 : now;
					quadCtrlState[i] = ctrlDown;
				}
			}
		}
	}

	/**
	 * Select the slot for a number key.
	 * Legacy number keys: number keys always select the left bar (0~8), modifier+number keys always the right bar (9~17).
	 * New logic: number keys select slot keyIndex of the active hotbar; modifier+number keys switch to slot keyIndex of the other (inactive) hotbar.
	 * @return whether selection succeeded (false if spectator or blocked by cross-side cooldown)
	 */
	private boolean selectSlot(int keyIndex, boolean ctrl, boolean doubleClick) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.player.isSpectator()) return false;

		int targetSlot;
		if (DHModConfig.INSTANCE.legacyNumberKeys) {
			targetSlot = ctrl ? keyIndex + 9 : keyIndex;
		} else {
			boolean targetLeft = ctrl ? !leftIsRealHotbar : leftIsRealHotbar;
			targetSlot = (targetLeft ? 0 : 9) + keyIndex;
		}
		boolean oldLeft = extendedHotbarSlot < 9;
		boolean newLeft = targetSlot < 9;

		if (oldLeft != newLeft) {
			long now = System.currentTimeMillis();
			if (now - lastBorderSwapTime >= BORDER_SWAP_COOLDOWN) {
				switchActiveSide(newLeft);
				lastBorderSwapTime = now;
			} else {
				return false; // In cooldown, ignore
			}
		}

		extendedHotbarSlot = targetSlot;
		client.player.getInventory().setSelectedSlot(targetSlot % 9);

		if (doubleClick) {
			swapSelectedSlotWithAbove(); // Double-click: swap with slot above
		}
		return true;
	}

	// ==================== Low-level slot operations ====================

	/**
	 * Unconditionally swap entire rows of items (including empty slots), for cross-border and R-key swaps.
	 * @param rowAStart inventory index start (0, 9, 18, 27)
	 * @param rowBStart inventory index start
	 */
	private static void swapTwoEntireRows(int rowAStart, int rowBStart) {
		for (int i = 0; i < 9; i++) {
			swapSlots(rowAStart + i, rowBStart + i);
		}
	}

	/**
	 * Swap two inventory slots (via three PICKUP operations, safe and independent of hotbar relationships).
	 * @param slotA inventory index (0~35)
	 * @param slotB inventory index (0~35)
	 */
	private static void swapSlots(int slotA, int slotB) {
		Minecraft client = Minecraft.getInstance();
		if (client.screen != null || client.gameMode == null || client.player == null
				|| client.player.isSpectator()) return;
		AbstractContainerMenu handler = client.player.containerMenu;
		if (handler == null) return;
		int syncId = handler.containerId;

		int screenSlotA = inventoryIndexToScreenSlot(slotA);
		int screenSlotB = inventoryIndexToScreenSlot(slotB);

		// If SWAP is enabled and one side is hotbar (0~8) and the other is backpack (9~35), use SWAP
		if (DHModConfig.INSTANCE.useSwapForHotbar) {
			boolean aIsHotbar = (slotA >= 0 && slotA <= 8);
			boolean bIsHotbar = (slotB >= 0 && slotB <= 8);
			if (aIsHotbar != bIsHotbar) { // One is hotbar, one is backpack
				int hotbarSlot = aIsHotbar ? slotA : slotB;
				int screenInventorySlot = aIsHotbar ? screenSlotB : screenSlotA;
				// SWAP: click backpack slot with hotbar number = hotbarSlot
				client.gameMode.handleContainerInput(syncId, screenInventorySlot, hotbarSlot, ContainerInput.SWAP, client.player);
				return;
			}
		}

		// Standard three-click exchange
		client.gameMode.handleContainerInput(syncId, screenSlotA, 0, ContainerInput.PICKUP, client.player);
		client.gameMode.handleContainerInput(syncId, screenSlotB, 0, ContainerInput.PICKUP, client.player);
		client.gameMode.handleContainerInput(syncId, screenSlotA, 0, ContainerInput.PICKUP, client.player);
	}

	/**
	 * Convert player inventory index (0~35) to screen handler slot ID.
	 */
	private static int inventoryIndexToScreenSlot(int invIndex) {
		// 0~8  -> 36~44 (hotbar)
		// 9~35 -> 9~35 (main inventory)
		if (invIndex < 9) {
			return 36 + invIndex;  // Hotbar slot
		} else {
			return invIndex;       // Main inventory slot
		}
	}
}