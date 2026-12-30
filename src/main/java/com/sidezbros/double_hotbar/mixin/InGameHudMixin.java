package com.sidezbros.double_hotbar.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.sidezbros.double_hotbar.DHModConfig;
import com.sidezbros.double_hotbar.DoubleHotbar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.option.AttackIndicator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.JumpingMount;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
public abstract class InGameHudMixin extends DrawableHelper {

	// 1.19.4 only has WIDGETS_TEXTURE + GUI_ICONS_TEXTURE, no separate hotbar sprites
	@Unique
	private static final Identifier WIDGETS_TEXTURE = new Identifier("textures/gui/widgets.png");

	@Shadow
	protected abstract PlayerEntity getCameraPlayer();
	@Shadow
	protected abstract void renderHotbarItem(MatrixStack matrices, int x, int y, float tickDelta, PlayerEntity player, ItemStack stack, int seed);
	@Shadow
	private int scaledWidth;
	@Shadow
	private int scaledHeight;

	// ============= 四行模式接管 =============
	@Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
	private void onRenderHotbar(float tickDelta, MatrixStack matrices, CallbackInfo ci) {
		if (DHModConfig.INSTANCE.displayDoubleHotbar
			&& !DHModConfig.INSTANCE.disableMod
			&& DHModConfig.INSTANCE.quadHotbar) {
			renderQuadHotbar(matrices, tickDelta);
			ci.cancel();
		}
	}

	@Unique
	private void renderQuadHotbar(MatrixStack matrices, float tickDelta) {
		PlayerEntity player = getCameraPlayer();
		if (player == null || DHModConfig.INSTANCE.disableMod) return;

		MinecraftClient client = MinecraftClient.getInstance();
		Arm offhandArm = player.getMainArm().getOpposite();

		// Layout: two columns of 182px each, centered
		int totalWidth = 181 * 2;
		int leftX = scaledWidth / 2 - totalWidth / 2;
		int rightX = leftX + 181;

		int bottomY = scaledHeight - 21 - DHModConfig.INSTANCE.shift;
		int topY = bottomY - 21;

		int realHotbarY = bottomY;
		int extraY = topY;
		if (DHModConfig.INSTANCE.reverseBars) {
			realHotbarY = topY;
			extraY = bottomY;
		}

		// --- Draw hotbar backgrounds + selection ---
		// (matches vanilla: push → translate(0,0,-90) → draw → pop)
		RenderSystem.setShaderTexture(0, WIDGETS_TEXTURE);
		matrices.push();
		matrices.translate(0, 0, -90);

		// 上半行
		int topLeftStart = DoubleHotbar.getBarRowStart(DoubleHotbar.BAR_TOP_LEFT);
		int topRightStart = DoubleHotbar.getBarRowStart(DoubleHotbar.BAR_TOP_RIGHT);
		renderHotbarBg(matrices, topLeftStart, leftX, extraY, false, -1);
		renderHotbarBg(matrices, topRightStart, rightX, extraY, false, -1);

		// 下半动态行
		boolean leftReal = DoubleHotbar.leftIsRealHotbar;
		int highlightSlot = DoubleHotbar.extendedHotbarSlot % 9;

		int bottomLeftStart = DoubleHotbar.getBarRowStart(DoubleHotbar.BAR_BOTTOM_LEFT);
		int bottomRightStart = DoubleHotbar.getBarRowStart(DoubleHotbar.BAR_BOTTOM_RIGHT);

		renderHotbarBg(matrices, bottomLeftStart, leftX, realHotbarY, leftReal, highlightSlot);
		renderHotbarBg(matrices, bottomRightStart, rightX, realHotbarY, !leftReal, highlightSlot);

		// --- Offhand slot ---
		ItemStack offhand = player.getOffHandStack();
		if (!offhand.isEmpty()) {
			int offX, offY = realHotbarY;
			if (offhandArm == Arm.LEFT) {
				// Offhand on LEFT (right-handed player)
				offX = leftX - 29;
				DrawableHelper.drawTexture(matrices, offX, scaledHeight - 23, 24, 22, 29, 24);
			} else {
				// Offhand on RIGHT (left-handed player)
				offX = rightX + 181;
				DrawableHelper.drawTexture(matrices, offX, scaledHeight - 23, 53, 22, 29, 24);
			}
			renderHotbarItem(matrices, offX + 3, offY + 3, tickDelta, player, offhand, 0);
		}

		matrices.pop();

		// --- Draw items (outside push/pop, like vanilla) ---
		int seed = 1;
		// Top rows
		seed = renderItems(matrices, tickDelta, player, topLeftStart, leftX, extraY, false, -1, seed);
		seed = renderItems(matrices, tickDelta, player, topRightStart, rightX, extraY, false, -1, seed);
		// Bottom rows
		seed = renderItems(matrices, tickDelta, player, bottomLeftStart, leftX, realHotbarY, leftReal, highlightSlot, seed);
		renderItems(matrices, tickDelta, player, bottomRightStart, rightX, realHotbarY, !leftReal, highlightSlot, seed);

		// --- Attack indicator (from GUI_ICONS_TEXTURE) ---
		if (client.options.getAttackIndicator().getValue() == AttackIndicator.HOTBAR) {
			float cooldown = player.getAttackCooldownProgress(0.0F);
			if (cooldown < 1.0F) {
				RenderSystem.setShaderTexture(0, GUI_ICONS_TEXTURE);
				int indicatorY = scaledHeight - 20;
				int indicatorX;
				if (offhandArm == Arm.RIGHT) {
					// Left-handed: indicator on left
					indicatorX = leftX - 22;
				} else {
					// Right-handed: indicator on right
					indicatorX = rightX + 181 + 6;
				}
				int progressHeight = (int) (cooldown * 19.0F);
				DrawableHelper.drawTexture(matrices, indicatorX, indicatorY, 0, 94, 18, 18);
				DrawableHelper.drawTexture(matrices, indicatorX, indicatorY + 18 - progressHeight,
						18, 112 - progressHeight, 18, progressHeight);
			}
		}

		RenderSystem.disableBlend();
	}

	/** Draw hotbar background row + selection highlight (inside push/pop block) */
	@Unique
	private void renderHotbarBg(MatrixStack matrices, int startIndex, int x, int y,
								 boolean isActiveRow, int highlightSlot) {
		DrawableHelper.drawTexture(matrices, x, y, 0, 0, 182, 22);

		// 高亮显示活跃（真实）的那一条底部快捷栏：仅让背景贴图叠一层半透明白色、显得更泛白
		if (isActiveRow && DHModConfig.INSTANCE.quadHotbar && DHModConfig.INSTANCE.highlightActiveBar) {
			fill(matrices, x, y, x + 182, y + 22, 0x40FFFFFF);
		}

		// Selection highlight (UV 0,22; 24×22)
		if (isActiveRow && highlightSlot >= 0 && highlightSlot < 9) {
			int selX = x + highlightSlot * 20 - 1;
			int selY = y - 1;
			DrawableHelper.drawTexture(matrices, selX, selY, 0, 22, 24, 22);
		}
	}

	/** Draw items for a hotbar row (outside push/pop block) */
	@Unique
	private int renderItems(MatrixStack matrices, float tickDelta, PlayerEntity player,
							int startIndex, int x, int y,
							boolean isActiveRow, int highlightSlot, int seed) {
		for (int slot = 0; slot < 9; slot++) {
			int itemX = x + slot * 20 + 3;
			int itemY = y + 3;
			ItemStack stack = player.getInventory().getStack(startIndex + slot);
			if (!stack.isEmpty()) {
				renderHotbarItem(matrices, itemX, itemY, tickDelta, player, stack, seed++);
				// Cooldown overlay on active selected slot
				if (isActiveRow && slot == highlightSlot) {
					MinecraftClient client = MinecraftClient.getInstance();
					if (client.options.getAttackIndicator().getValue() == AttackIndicator.HOTBAR) {
						float cooldown = player.getItemCooldownManager().getCooldownProgress(
								stack.getItem(), tickDelta);
						if (cooldown > 0.0F) {
							int coverHeight = (int) (16 * cooldown);
							int top = itemY + 16 - coverHeight;
							fill(matrices, itemX, top, itemX + 16, itemY + 16, 0x80FFFFFF);
						}
					}
				}
			}
		}
		return seed;
	}

	// ============= 双行模式（quadHotbar = false） =============

	@Inject(method = "renderHotbar", at = @At("TAIL"))
	private void renderHotbarTailDual(float tickDelta, MatrixStack matrices, CallbackInfo info) {
		if (!DHModConfig.INSTANCE.quadHotbar && DHModConfig.INSTANCE.displayDoubleHotbar && !DHModConfig.INSTANCE.disableMod) {
			int shiftY = 21 + DHModConfig.INSTANCE.shift;
			int y = scaledHeight - 22 - shiftY;
			if (DHModConfig.INSTANCE.reverseBars) {
				y = scaledHeight - 22;
			}

			// Second hotbar row background
			RenderSystem.setShaderTexture(0, WIDGETS_TEXTURE);
			DrawableHelper.drawTexture(matrices,
					scaledWidth / 2 - 91, y,
					0, 0,
					182, 22 - DHModConfig.INSTANCE.renderCrop);

			// Items from extra inventory row
			if (getCameraPlayer() != null) {
				int m = 1;
				for (int n2 = 0; n2 < 9; ++n2) {
					int o = scaledWidth / 2 - 90 + n2 * 20 + 2;
					int p = y + 3;
					this.renderHotbarItem(matrices, o, p, tickDelta, getCameraPlayer(),
							getCameraPlayer().getInventory().getStack(n2 + DHModConfig.INSTANCE.inventoryRow * 9), m++);
				}
			}
		}
	}

	// ============= 状态栏与底部 HUD 位置调整 =============

	/** 底部 HUD（状态栏、经验条、坐骑条、物品名称提示等）需要上移的像素数 */
	@Unique
	private int getHudShiftOffset() {
		if (DHModConfig.INSTANCE.quadHotbar) {
			return DHModConfig.INSTANCE.shift + 22;
		}
		return 21 + DHModConfig.INSTANCE.shift;
	}

	/** 是否需要对底部 HUD 应用上移（旁观者模式保持原版不动） */
	@Unique
	private boolean shouldShiftBottomHud() {
		if (!DHModConfig.INSTANCE.displayDoubleHotbar || DHModConfig.INSTANCE.disableMod) return false;
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.player.isSpectator()) return false;
		return getCameraPlayer() != null && !getCameraPlayer().isSpectator();
	}

	@Inject(method = "renderStatusBars", at = @At("HEAD"))
	public void shiftStatusBars(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.push();
			matrices.translate(0, -getHudShiftOffset(), 0);
		}
	}

	@Inject(method = "renderStatusBars", at = @At("RETURN"))
	public void returnStatusBars(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.pop();
		}
	}

	// 1.19.4 中经验条/等级、坐骑生命、坐骑跳跃条、手持物品名称都在 renderStatusBars 之外单独绘制，
	// 若不上移会与四重快捷栏的上排重叠（经验条会横穿第一排格子），这里逐个补上同样的位移。

	@Inject(method = "renderExperienceBar", at = @At("HEAD"))
	public void shiftExperienceBar(MatrixStack matrices, int x, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.push();
			matrices.translate(0, -getHudShiftOffset(), 0);
		}
	}

	@Inject(method = "renderExperienceBar", at = @At("RETURN"))
	public void returnExperienceBar(MatrixStack matrices, int x, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.pop();
		}
	}

	@Inject(method = "renderMountJumpBar", at = @At("HEAD"))
	public void shiftMountJumpBar(JumpingMount mount, MatrixStack matrices, int x, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.push();
			matrices.translate(0, -getHudShiftOffset(), 0);
		}
	}

	@Inject(method = "renderMountJumpBar", at = @At("RETURN"))
	public void returnMountJumpBar(JumpingMount mount, MatrixStack matrices, int x, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.pop();
		}
	}

	@Inject(method = "renderMountHealth", at = @At("HEAD"))
	public void shiftMountHealth(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.push();
			matrices.translate(0, -getHudShiftOffset(), 0);
		}
	}

	@Inject(method = "renderMountHealth", at = @At("RETURN"))
	public void returnMountHealth(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.pop();
		}
	}

	@Inject(method = "renderHeldItemTooltip", at = @At("HEAD"))
	public void shiftHeldItemTooltip(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.push();
			matrices.translate(0, -(getHudShiftOffset() + getTooltipExtraShift()), 0);
		}
	}

	@Inject(method = "renderHeldItemTooltip", at = @At("RETURN"))
	public void returnHeldItemTooltip(MatrixStack matrices, CallbackInfo info) {
		if (shouldShiftBottomHud()) {
			matrices.pop();
		}
	}

	/**
	 * 与主分支 fixTooltipYForStatusBars 等价的逻辑：
	 * 手持物品名称若会压到生命值/吸收生命/护甲条，则额外上移到状态栏上方，
	 * 但相对状态栏底部最多上移 tooltipOffset 像素。
	 */
	@Unique
	private int getTooltipExtraShift() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.interactionManager == null) return 0;
		if (DHModConfig.INSTANCE.disableMod || !client.interactionManager.hasStatusBars()) return 0;

		PlayerEntity player = client.player;
		int baseY = scaledHeight - 59;
		int barBottomY = scaledHeight - 39;

		float maxHealth = (float) player.getAttributeValue(EntityAttributes.GENERIC_MAX_HEALTH);
		float absorption = player.getAbsorptionAmount();
		int healthRows = MathHelper.ceil((maxHealth + absorption) / 2.0F / 10.0F);
		int lineHeight = Math.max(10 - (healthRows - 2), 3);
		int healthTop = barBottomY - (healthRows - 1) * lineHeight;

		int armor = player.getArmor();
		int statusTop = armor > 0 ? healthTop - 10 : healthTop;

		int tooltipBottom = baseY + 9;
		if (tooltipBottom > statusTop) {
			int newY = statusTop - 9 - 2;
			int minY = barBottomY - DHModConfig.INSTANCE.tooltipOffset;
			if (newY < minY) {
				newY = minY;
			}
			return baseY - newY;
		}
		return 0;
	}

}
