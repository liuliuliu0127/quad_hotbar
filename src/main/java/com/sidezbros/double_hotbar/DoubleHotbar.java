package com.sidezbros.double_hotbar;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;

public class DoubleHotbar implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("double_hotbar");

    // --- 四行模式核心状态 ---
    /** 虚拟槽位 0~17：0~8 表示左下是真实快捷栏，9~17 表示右下是真实快捷栏 */
    public static int extendedHotbarSlot = 0;
    /** true 表示左侧(0~8)是当前玩家的快捷栏，false 表示右侧(27~35)是快捷栏 */
    public static boolean leftIsRealHotbar = true;

    // 防快速滚动跨边界交换的计时
    private static long lastBorderSwapTime = 0;
    private static final long BORDER_SWAP_COOLDOWN = 250; // 毫秒

    // --- 四栏显示映射（新换行逻辑使用） ---
    public static final int BAR_TOP_LEFT = 0;
    public static final int BAR_TOP_RIGHT = 1;
    public static final int BAR_BOTTOM_LEFT = 2;
    public static final int BAR_BOTTOM_RIGHT = 3;

    /**
     * 四栏各自显示的背包行起始索引（0, 9, 18, 27），顺序：左上、右上、左下、右下。
     * 不变量：它是 {0,9,18,27} 的一个排列，且当前活跃（真实）一侧的底栏始终显示 0（真实快捷栏）。
     * 旧版交换方法开启时显示映射固定，不读取该数组（由旧版固定映射决定）。
     */
    private static final int[] barRowStarts = {18, 9, 0, 27};

    // --- 原模组保留字段 ---
    private static KeyBinding keyBinding;
    private static KeyBinding modifierKeyBinding;
    private boolean[] hotbarKeys = new boolean[10];
    private boolean[] quadCtrlState = new boolean[9];
    // 新数字键逻辑下记录上一次数字键是否真正选中成功及选中的虚拟槽位，用于辅助键+数字键双击判定
    private final boolean[] quadLastSelectOk = new boolean[9];
    private final int[] quadLastSelectedSlot = new int[9];
    private long[] timer = new long[10];
    private boolean alreadySwapped = false;
    // --- 新增 ---
    private boolean ctrlWhenRPressed = false;  // 记录按下 R 时是否按着 Ctrl

    public static final Identifier WOOSH_SOUND_ID = Identifier.of("double_hotbar", "woosh");
    private static final KeyBinding.Category KEYBIND_CATEGORY = KeyBinding.Category.create(Identifier.of("double_hotbar", "keybinds"));
    public static SoundEvent WOOSH_SOUND_EVENT = SoundEvent.of(WOOSH_SOUND_ID);

    @Override
    public void onInitializeClient() {
        DHModConfig.init();
        Registry.register(Registries.SOUND_EVENT, WOOSH_SOUND_ID, WOOSH_SOUND_EVENT);

        modifierKeyBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.double_hotbar.modifier", InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_CONTROL, KEYBIND_CATEGORY));

        keyBinding = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.double_hotbar.swap", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_R, KEYBIND_CATEGORY));

        // 每一 tick 处理按键和滚轮（滚轮逻辑已移至 MouseMixin，这里不再处理）
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (DHModConfig.INSTANCE.disableMod) return;
            // 旁观者模式下原版用数字键/滚轮操作旁观菜单，且不能改动物品栏；
            // 模组的选格/交换逻辑整体让位，避免与旁观模式冲突或误发点击包。
            if (client.player != null && client.player.isSpectator()) return;
            // 旧版交换方法开启时，让动态显示映射跟随旧版固定映射，保证运行中切换设置时状态一致
            if (DHModConfig.INSTANCE.legacySwapMethod) syncBarRowStartsToLegacy();
            if (DHModConfig.INSTANCE.quadHotbar) {
                // ========== 四行模式 ==========
                if (DHModConfig.INSTANCE.holdToSwap) {
                    boolean ctrlDown = modifierKeyBinding.isPressed();
                    if (keyBinding.isPressed() != this.hotbarKeys[9]) {
                        this.hotbarKeys[9] = keyBinding.isPressed();
                        if (keyBinding.isPressed()) {
                            timer[9] = Instant.now().toEpochMilli();
                            ctrlWhenRPressed = ctrlDown;   // 记录按下时的 Ctrl 状态
                        } else {
                            if (Instant.now().toEpochMilli() - timer[9] < DHModConfig.INSTANCE.holdTime) {
                                // 短按
                                if (ctrlWhenRPressed) {
                                    performCtrlShortSwap();
                                } else {
                                    // 原有短按逻辑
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
                    if (!this.alreadySwapped && keyBinding.isPressed()
                            && Instant.now().toEpochMilli() - timer[9] > DHModConfig.INSTANCE.holdTime) {
                        // 长按
                        if (ctrlWhenRPressed) {
                            performCtrlLongSwap();
                        } else {
                            // 原有长按逻辑
                            if (DHModConfig.INSTANCE.holdToSwapBar) {
                                onSwapKeyPressed();
                            } else {
                                swapSelectedSlotWithAbove();
                            }
                        }
                        this.alreadySwapped = true;
                    }
                } else {
                    while (keyBinding.wasPressed()) {
                        boolean ctrlDown = modifierKeyBinding.isPressed();
                        if (ctrlDown) {
                            performCtrlShortSwap();
                        } else {
                            onSwapKeyPressed();
                        }
                    }
                }
                // 双击数字键（四行模式用 swapSlotWithRowBelow）
                handleQuadHotbarKeybinds(client);
                //if (client.player != null) {
                //    client.player.getInventory().setSelectedSlot(extendedHotbarSlot % 9);
                //}
                // 同步外部 selectedSlot 变化（服务器/其他模组）
                if (client.player != null) {
                    int realSlot = client.player.getInventory().getSelectedSlot();
                    int expectedSlot = extendedHotbarSlot % 9;
                    if (realSlot != expectedSlot) {
                        // 外部修改了选中栏，更新虚拟槽位（保持当前左右侧不变，不触发交换）
                        extendedHotbarSlot = (leftIsRealHotbar ? 0 : 9) + realSlot;
                    }
                }
            } else {
                // ========== 双行模式（原版逻辑，完全复原） ==========
                if (DHModConfig.INSTANCE.holdToSwap) {
                    if (keyBinding.isPressed() != this.hotbarKeys[9]) {
                        this.hotbarKeys[9] = keyBinding.isPressed();
                        if (keyBinding.isPressed()) {
                            timer[9] = Instant.now().toEpochMilli();
                        } else {
                            if (Instant.now().toEpochMilli() - timer[9] < DHModConfig.INSTANCE.holdTime) {
                                this.swapStack(client.player, !DHModConfig.INSTANCE.holdToSwapBar, client.player.getInventory().getSelectedSlot());
                            } else {
                                this.alreadySwapped = false;
                            }
                        }
                    }
                    if (!this.alreadySwapped && keyBinding.isPressed()
                            && Instant.now().toEpochMilli() - timer[9] > DHModConfig.INSTANCE.holdTime) {
                        this.swapStack(client.player, DHModConfig.INSTANCE.holdToSwapBar, client.player.getInventory().getSelectedSlot());
                        this.alreadySwapped = true;
                    }
                } else {
                    while (keyBinding.wasPressed()) {
                        this.swapStack(client.player, true, 0);
                    }
                }
                if (isCreativeHotbarSaveLoad(client)) {
                    // 创造模式 C/X + 数字键用于保存/加载快捷栏，双击交换让位给原版
                    suppressHotbarKeyHandling(client);
                } else if (DHModConfig.INSTANCE.allowDoubleTap) {
                    for (int i = 0; i < 9; i++) {
                        if (client.options.hotbarKeys[i].isPressed() != this.hotbarKeys[i]) {
                            this.hotbarKeys[i] = client.options.hotbarKeys[i].isPressed();
                            if (client.options.hotbarKeys[i].isPressed()) {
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

    // ==================== 双行模式交换（原版逻辑） ====================
    public void swapStack(PlayerEntity player, boolean fullRow, int slot) {
        ClientPlayerInteractionManager interactionManager = MinecraftClient.getInstance().interactionManager;
        int inventoryRow = DHModConfig.INSTANCE.inventoryRow * 9;
        boolean playSound = false;

        if (interactionManager == null || player == null || player.isSpectator() || DHModConfig.INSTANCE.disableMod) {
            return;
        }

        if (fullRow) {
            for (int i = 0; i < 9; i++) {
                if(!player.getInventory().getStack(i).equals(player.getInventory().getStack(inventoryRow + i))) {
                    interactionManager.clickSlot(player.playerScreenHandler.syncId, inventoryRow + i, i, SlotActionType.SWAP, player);
                    playSound = true;
                }
            }
        } else if(!player.getInventory().getStack(slot).equals(player.getInventory().getStack(inventoryRow + slot))) {
            interactionManager.clickSlot(player.playerScreenHandler.syncId, inventoryRow + slot, slot, SlotActionType.SWAP, player);
            playSound = true;
        }

        if (playSound) {
            player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
        }
    }

    // ==================== 核心交换逻辑 ====================

    /**
     * 由滚轮事件调用（在 MouseMixin 中）。
     * @param amount 滚动量：正数向上滚，负数向下滚
     */
    public static void onMouseScroll(double amount) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.player.isSpectator() || DHModConfig.INSTANCE.disableMod || !DHModConfig.INSTANCE.quadHotbar) return;

        int oldSlot = extendedHotbarSlot;
        // 上滚增加槽位，下滚减少槽位（符合多数玩家习惯）
        int newSlot = oldSlot - (int) Math.signum(amount);
        if (newSlot < 0) newSlot = 17;
        if (newSlot > 17) newSlot = 0;

        boolean oldLeft = oldSlot < 9;
        boolean newLeft = newSlot < 9;

        // 跨边界时需要整行交换
        if (oldLeft != newLeft) {
            long now = System.currentTimeMillis();
            if (now - lastBorderSwapTime < BORDER_SWAP_COOLDOWN) {
                // 冷却中：不处理本次滚动，保持槽位不变
                return;
            }
            // 跨边界：切换活跃侧（旧版固定与 27~35 互换；新逻辑与即将活跃的底栏所显示的行互换）
            switchActiveSide(newLeft);
            lastBorderSwapTime = now;
        }

        extendedHotbarSlot = newSlot;
        // 同步原版 selectedSlot
        client.player.getInventory().setSelectedSlot(newSlot % 9);
    }

    /**
     * R 键按下时调用，根据当前快捷栏位置执行对应的四行交换。
     */
    private static void onSwapKeyPressed() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.player.isSpectator()) return;

        if (DHModConfig.INSTANCE.legacySwapMethod) {
            // 旧版逻辑：两列同时做实体整行交换
            if (leftIsRealHotbar) {
                // 左真实：交换 左下(0~8) ↔ 左上(18~26)，同时 右下(27~35) ↔ 右上(9~17)
                swapTwoEntireRows(0, 18);
                swapTwoEntireRows(27, 9);
            } else {
                // 右真实：交换 右下(0~8) ↔ 右上(9~17)，同时 左下(27~35) ↔ 左上(18~26)
                swapTwoEntireRows(0, 9);
                swapTwoEntireRows(27, 18);
            }
        } else {
            // 新逻辑（方案 C）：只对活跃列做实体整行交换，非活跃列仅翻转显示映射，不搬动物品、不发点击包
            swapTwoEntireRows(0, barRowStarts[activeTopBar()]);
            flipInactiveColumnDisplay();
        }
        if (client.player != null) {
            client.player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
        }
    }

    /**
     * 四行模式：长按R时，将当前选中的槽位与上方对应的槽位交换。
     * 目标为活跃列上方那一栏当前显示的背包行：旧版下为左 18~26 / 右 9~17，新逻辑下跟随显示映射。
     */
    private void swapSelectedSlotWithAbove() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return;
        int selected = extendedHotbarSlot % 9;
        int sourceSlot = selected;
        int targetSlot = getBarRowStart(activeTopBar()) + selected;
        swapSlots(sourceSlot, targetSlot);
        client.player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
    }

    /**
     * Ctrl + 短按 R：只交换真实快捷栏整行与活跃列上方的背包行
     */
    private void performCtrlShortSwap() {
        swapTwoEntireRows(0, getBarRowStart(activeTopBar()));
        MinecraftClient.getInstance().player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
    }

    /**
     * Ctrl + 长按 R：交换非活跃列的两整行。
     * 旧版：物理交换这两整行物品（背包内部两行真实互换）。
     * 新逻辑：只翻转非活跃列上下两栏的显示映射，不移动物品、不发点击包。
     */
    private void performCtrlLongSwap() {
        if (DHModConfig.INSTANCE.legacySwapMethod) {
            swapTwoEntireRows(getBarRowStart(inactiveBottomBar()), getBarRowStart(inactiveTopBar()));
        } else {
            flipInactiveColumnDisplay();
        }
        MinecraftClient.getInstance().player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
    }

    /** 仅翻转非活跃列上下两栏的显示映射（不移动物品、不发点击包） */
    private static void flipInactiveColumnDisplay() {
        int inactiveTop = inactiveTopBar();
        int inactiveBottom = inactiveBottomBar();
        int tmp = barRowStarts[inactiveTop];
        barRowStarts[inactiveTop] = barRowStarts[inactiveBottom];
        barRowStarts[inactiveBottom] = tmp;
    }

    // ==================== 四栏显示映射与跨侧切换 ====================

    /**
     * 获取指定栏当前显示的背包行起始索引（0/9/18/27）。
     * 旧版交换方法下返回旧版固定映射；新逻辑下返回动态显示映射。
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

    /** 活跃（真实）底栏正上方那一栏 */
    private static int activeTopBar() {
        return leftIsRealHotbar ? BAR_TOP_LEFT : BAR_TOP_RIGHT;
    }

    /** 非活跃侧上方那一栏 */
    private static int inactiveTopBar() {
        return leftIsRealHotbar ? BAR_TOP_RIGHT : BAR_TOP_LEFT;
    }

    /** 非活跃侧底栏 */
    private static int inactiveBottomBar() {
        return leftIsRealHotbar ? BAR_BOTTOM_RIGHT : BAR_BOTTOM_LEFT;
    }

    /** 旧版模式下把动态映射同步回旧版固定映射，便于之后切换回新逻辑时状态一致。 */
    private static void syncBarRowStartsToLegacy() {
        barRowStarts[BAR_TOP_LEFT] = 18;
        barRowStarts[BAR_TOP_RIGHT] = 9;
        barRowStarts[BAR_BOTTOM_LEFT] = leftIsRealHotbar ? 0 : 27;
        barRowStarts[BAR_BOTTOM_RIGHT] = leftIsRealHotbar ? 27 : 0;
    }

    /**
     * 跨左右边界切换活跃侧。
     * 旧版：固定把 0~8 与 27~35 整行互换（保持原有行为）。
     * 新逻辑：把 0~8 与即将变为活跃侧的底栏当前显示的那一行整行互换，并交换左右底栏的显示映射，
     * 使切换前后各栏视觉内容保持不变，且活跃底栏始终对应真实快捷栏 0~8。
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
     * 判断当前是否处于原版“创造模式快捷栏保存/加载”场景：创造模式、未打开任何界面，
     * 且按住了保存(C)或加载(X)激活键（键位可在原版按键设置中修改）。
     */
    public static boolean isCreativeHotbarSaveLoad(MinecraftClient client) {
        if (client.player == null || client.currentScreen != null || !client.player.isInCreativeMode()) return false;
        return client.options.saveToolbarActivatorKey.isPressed() || client.options.loadToolbarActivatorKey.isPressed();
    }

    /**
     * 原版接管数字键时同步按键边沿状态但不触发模组逻辑，并清空计时，
     * 避免松开后残留的双击判定被误判成双击交换。
     */
    private void suppressHotbarKeyHandling(MinecraftClient client) {
        boolean ctrlDown = modifierKeyBinding.isPressed();
        for (int i = 0; i < 9; i++) {
            boolean pressed = client.options.hotbarKeys[i].isPressed();
            if (pressed != hotbarKeys[i]) {
                hotbarKeys[i] = pressed;
                timer[i] = 0;
                quadCtrlState[i] = ctrlDown;
                quadLastSelectOk[i] = false;
            }
        }
    }

    private void handleQuadHotbarKeybinds(MinecraftClient client) {
        if (client.player == null) return;
        // 创造模式下 C(保存)/X(加载) + 数字键属于原版快捷栏存档功能：
        // 这里必须让位，否则跨列时会整行互换 0~8 与 27~35，导致保存/加载到错误的行。
        if (isCreativeHotbarSaveLoad(client)) {
            suppressHotbarKeyHandling(client);
            return;
        }
        boolean ctrlDown = modifierKeyBinding.isPressed();

        for (int i = 0; i < 9; i++) {
            boolean isPressed = client.options.hotbarKeys[i].isPressed();
            if (isPressed != hotbarKeys[i]) {
                hotbarKeys[i] = isPressed;
                if (isPressed) {
                    long now = Instant.now().toEpochMilli();
                    boolean doubleTap = DHModConfig.INSTANCE.allowDoubleTap
                            && now - timer[i] < DHModConfig.INSTANCE.doubleTapWindow
                            && ctrlDown == quadCtrlState[i];
                    boolean handled = false;

                    if (doubleTap && !DHModConfig.INSTANCE.legacyNumberKeys && ctrlDown) {
                        // 新数字键逻辑：辅助键+数字键双击 -> 直接对第一次按下指向的那条（原本非活跃的）
                        // 快捷栏第 i 格与其正上方一格做真实交换，不再重新按“另一侧”判定导致弹回原侧
                        if (quadLastSelectOk[i] && extendedHotbarSlot == quadLastSelectedSlot[i]
                                && extendedHotbarSlot % 9 == i) {
                            swapSelectedSlotWithAbove();
                            handled = true;
                        }
                    }

                    if (!handled) {
                        // 新逻辑下辅助键+数字键若首次按下被跨侧冷却拦下，双击判定不成立时按单击重试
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
     * 选中数字键对应的格子。
     * 旧版数字快捷键：数字键固定选左栏(0~8)，辅助键+数字键固定选右栏(9~17)。
     * 新逻辑：数字键选中当前活跃快捷栏的第 keyIndex 格；辅助键+数字键切到另一侧（非活跃）快捷栏的第 keyIndex 格。
     * @return 是否成功选中（旁观/跨侧冷却中返回 false）
     */
    private boolean selectSlot(int keyIndex, boolean ctrl, boolean doubleClick) {
        MinecraftClient client = MinecraftClient.getInstance();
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
                //client.player.playSound(WOOSH_SOUND_EVENT, 0.01f * DHModConfig.INSTANCE.wooshVolume, 1f);
            } else {
                return false; // 冷却中无效
            }
        }

        extendedHotbarSlot = targetSlot;
        client.player.getInventory().setSelectedSlot(targetSlot % 9);

        if (doubleClick) {
            swapSelectedSlotWithAbove(); // 双击额外交换
        }
        return true;
    }


    // ==================== 底层槽位操作 ====================

    /**
     * 无条件交换整行物品（包括空位），用于跨边界和R键交换。
     * @param rowAStart 物品栏索引起始（0, 9, 18, 27）
     * @param rowBStart 物品栏索引起始
     */
    private static void swapTwoEntireRows(int rowAStart, int rowBStart) {
        for (int i = 0; i < 9; i++) {
            swapSlots(rowAStart + i, rowBStart + i);
        }
    }

    /**
     * 交换两个物品栏槽位（通过三次 PICKUP 操作，安全且不依赖快捷栏关系）。
     * @param slotA 物品栏索引（0~35）
     * @param slotB 物品栏索引（0~35）
     */
    private static void swapSlots(int slotA, int slotB) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen != null || client.interactionManager == null || client.player == null
                || client.player.isSpectator()) return;
        ScreenHandler handler = client.player.playerScreenHandler;
        int syncId = handler.syncId;

        int screenSlotA = inventoryIndexToScreenSlot(slotA);
        int screenSlotB = inventoryIndexToScreenSlot(slotB);

        // 如果启用了 SWAP，且一方是快捷栏（0~8），另一方是背包（9~35），则使用 SWAP
        if (DHModConfig.INSTANCE.useSwapForHotbar) {
            boolean aIsHotbar = (slotA >= 0 && slotA <= 8);
            boolean bIsHotbar = (slotB >= 0 && slotB <= 8);
            if (aIsHotbar != bIsHotbar) { // 一方快捷栏，一方背包
                int hotbarSlot = aIsHotbar ? slotA : slotB;
                //int inventorySlot = aIsHotbar ? slotB : slotA;
                int screenInventorySlot = aIsHotbar ? screenSlotB : screenSlotA;
                // SWAP：点击背包槽位，热键栏编号 = hotbarSlot
                client.interactionManager.clickSlot(syncId, screenInventorySlot, hotbarSlot, SlotActionType.SWAP, client.player);
                return;
            }
        }

        // 标准的三次点击交换
        client.interactionManager.clickSlot(syncId, screenSlotA, 0, SlotActionType.PICKUP, client.player);
        client.interactionManager.clickSlot(syncId, screenSlotB, 0, SlotActionType.PICKUP, client.player);
        client.interactionManager.clickSlot(syncId, screenSlotA, 0, SlotActionType.PICKUP, client.player);
    }

    /**
     * 将玩家物品栏索引（0~35）转换为 playerScreenHandler 中的槽位 ID。
     */
    private static int inventoryIndexToScreenSlot(int invIndex) {
        // 0~8  -> 36~44 (快捷栏)
        // 9~35 -> 9~35 (主背包)
        if (invIndex < 9) {
            return 36 + invIndex;  // 快捷栏槽位
        } else {
            return invIndex;       // 主背包槽位
        }
    }

    // ==================== 保留原模组声音等 ====================
    // 如果需要播声效，可在 swapSlots 中加上判断，这里暂时略去以保持清晰。
}