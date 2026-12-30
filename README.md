## 中文

# 四重快捷栏 (Quad Hotbar)

> 魔改了双重快捷栏模组使其支持4重快捷栏的显示与快捷交互.  
> 目前支持我的世界 1.19.4,1.21.9–26.1.2 版本

**四重快捷栏 (Quad Hotbar)** 是双重快捷栏 (Double Hotbar) 模组的一个分支版本，灵感来源于 多重快捷栏、忄夬扌疌木兰 及 HyskLongHotbar 模组。  
本模组**完整保留**了原双重快捷栏的全部功能，并新增了**2×2 四重快捷栏布局**——相当于两个双重快捷栏并排，屏幕底部最多同时显示 18 个物品格子。

> **注意**  
> 本模组**并不会**实际扩展玩家的快捷栏容量或背包容量，它只改变了 HUD 显示和物品切换逻辑。  
> 本模组纯客户端运行，服务器无需安装。

### 主要特性
1. **四重快捷栏布局** – 四行物品栏以 2×2 左右两列显示；活跃侧底栏始终是真实快捷栏（0–8），四栏始终各显示背包一行（0–8、9–17、18–26、27–35 各出现一次）。
2. **智能滚动** – 鼠标滚轮在底部 18 个虚拟格间循环（首尾回绕）；跨左右侧时自动切换活跃侧，并把真实快捷栏与目标底栏当前显示的行整行互换（“旧版交换方法”下固定为 0–8 ↔ 27–35）；跨侧冷却 250ms，冷却中的跨侧操作被忽略。
3. **快捷键** – 详见下方“默认操作”与“操作说明”。
4. **保留原双重快捷栏全部功能** – 长按交换、双击窗口、音效等完全可用。

### 布局说明

> 初始布局（也是“旧版交换方法”下的布局，槽位范围均为背包索引）：
> 左上 18–26 | 右上 9–17
> 左下 0–8 或 27–35 | 右下 27–35 或 0–8（随活跃侧互换）

- 默认新逻辑下，整行交换或 `Ctrl`+长按 `R` 只翻转**非活跃列**上下两栏的显示映射，不搬动物品（例如左活跃时按一次 `R`：左列变为上 18–26 / 下 0–8，右列变为上 27–35 / 下 9–17）。
- 活跃行（带有高亮选择框的那一行）随滚轮或数字键左右切换，跨边界自动换行。开启“高亮显示活跃快捷栏”后，活跃的那一条底部快捷栏背景贴图会更泛白。

### 默认操作

| 操作 | 按键 |
|--------------------------|--------------------------------|
| 整行交换（新逻辑只动活跃列，非活跃列仅翻转显示） | 短按 `R`（可配置） |
| 交换单个选中格 | 长按 `R`（可配置） |
| 选中活跃快捷栏格子 1–9 | `1` – `9` |
| 切到另一侧快捷栏格子 1–9 | `Ctrl`（可配置） + `1` – `9` |
| 双击：活跃栏该格 ↔ 正上方一格 | 双击 `1` – `9` |
| 双击：切到另一侧栏并交换其该格 ↔ 正上方一格 | `Ctrl`（可配置） + 双击 `1` – `9` |
| 循环 18 个底层虚拟格（跨侧自动换行） | 鼠标滚轮 |
| 修饰键（独立键位“四重快捷栏辅助热键”） | 默认 `Ctrl`（可配置） |
| 只交换真实快捷栏整行 | `Ctrl`（可配置） + 短按 `R`（可配置） |
| 翻转非活跃列上下两栏（旧版下真实交换背包两行） | `Ctrl`（可配置） + 长按 `R`（可配置） |

### 操作说明
- **改键**：交换键 `key.double_hotbar.swap`（默认 `R`，“交换快捷栏”）、辅助键 `key.double_hotbar.modifier`（默认 `Ctrl`，“四重快捷栏辅助热键”）；数字键及原版保存/加载快捷栏激活键沿用原版绑定。辅助键需在按下 `R` 的瞬间按住。
- **数字键**：默认 `1`–`9` 选中当前活跃栏对应格，`Ctrl`+`1`–`9` 切到另一侧栏对应格；开启“启用旧版数字快捷键”后恢复“数字固定选左栏、`Ctrl`+数字固定选右栏”。
- **数字键双击交换**：同数字键、同修饰键状态且在 `doubleTapWindow`（默认 300ms）内连按两次，交换“该格 ↔ 正上方一格”。`Ctrl`+双击时第一次先切到另一侧栏，第二次直接交换该栏对应格与上方格（不弹回）；关闭 `allowDoubleTap` 后不触发任何双击交换。
- **“正上方”**指同列上方那一栏**当前显示的行**中的对应格：新逻辑下会随翻转/整行交换变化，旧版固定为左上 18–26、右上 9–17。
- **`R` 配置**：`holdToSwap=false` 关闭长按（每次按 `R` 即整行交换，`Ctrl`+长按不可用）；`holdToSwapBar=true` 对调短按/长按效果；`holdTime` 为短按/长按判定阈值（默认 200ms）。
- **创造模式**：按住原版“保存/加载快捷栏”激活键（默认 `C`/`X`，可改键）+ 数字键时模组让位，由原版对真实快捷栏（0–8，即高亮活跃列）保存/加载。
- **旁观者模式**：模组不接管，全部走原版（旁观菜单/飞行速度）。
- **双行模式**（`quadHotbar=false`）：沿用原 Double Hotbar：`R` 在快捷栏与 `inventoryRow` 指定行之间交换（受 `holdToSwap`、`holdToSwapBar` 控制）；双击数字 `i` 交换快捷栏第 `i` 格与该行第 `i` 格。上表左右栏规则不适用于双行模式。

### 安装方法
1. 安装对应版本的 **Fabric Loader**。
2. 下载 **Fabric API** 和**Cloth Config API**并放入 `mods` 文件夹。
3. 将 Quad Hotbar 模组文件放入 `mods` 文件夹。
4. 启动游戏。若安装了 **Mod Menu**，可在模组列表中直接打开配置界面。

### 配置说明
模组使用 **Cloth Config** 提供游戏内配置界面且基础设置与原双重快捷栏保持一致（推荐搭配 Mod Menu），你也可以手动编辑 `config/double_hotbar.json`(本模组与原双重快捷栏共享配置文件)。  
主要选项：
- `quadHotbar` – 开启/关闭四重快捷栏模式。
- `inventoryRow` – 双行模式下显示背包的哪一行。
- `shift` – 额外快捷栏的垂直偏移。
- `renderCrop` – 第二行快捷栏背景的裁剪高度。
- `holdToSwap` / `holdToSwapBar` / `holdTime` – `R` 键行为（见“操作说明”）。
- `allowDoubleTap` / `doubleTapWindow` – 数字键双击交换开关与判定窗口。
- `highlightActiveBar` – 高亮显示活跃快捷栏：活跃底栏背景贴图更泛白（默认关闭）。
- `legacySwapMethod` – 旧版交换方法：开启后整行交换同时真实交换左右两列、`Ctrl`+长按 `R` 真实交换背包两行；关闭时只换活跃列，非活跃列仅翻转显示（默认关闭）。
- `legacyNumberKeys` – 启用旧版数字快捷键：开启后数字键固定选左栏、辅助键+数字键固定选右栏；关闭时数字键选活跃栏、辅助键+数字键切另一侧栏（默认关闭）。
- `wooshVolume` – 交换音效音量。
- `reverseBars` – 交换主快捷栏与额外行的上下位置。
- `useSwapForHotbar` – 快捷栏（0–8）与背包行之间的交换使用 `SWAP` 操作（默认开启）；关闭则用三次 `PICKUP`，两行都在背包内（仅旧版交换方法下）始终用三次 `PICKUP`。

---

## English

# Quad Hotbar

> Modified double hotbar mod that expands the HUD for more than 2 rows of hotbar.  
> Currently supports Minecraft 1.19.4,1.21.9–26.1.2

**Quad Hotbar** is a fork of the Double Hotbar mod, inspired by Multi Hotbar, Hot Baaaar, and Hysk LongHotbar.  
It retains **all** original Double Hotbar features while adding a new 2×2 quad hotbar layout – essentially two double hotbars side by side, giving you 18 visible inventory slots at the bottom of the screen.

> **Important**  
> This mod does **not** actually expand your hotbar or inventory capacity. It only makes extra inventory rows visible and easier to manage.  
> It is a **client‑side only** mod; no server installation is required.

### Features
1. **Quad Hotbar Layout** – Four inventory rows are shown in a 2×2 left/right layout; the bottom bar on the active side is always the real hotbar (0–8), and the four bars always show the four inventory rows (0–8, 9–17, 18–26, 27–35) exactly once each.
2. **Smart Scrolling** – Mouse wheel cycles through the 18 bottom virtual slots (wrapping around); crossing between left and right switches the active side and swaps the real hotbar with the row currently shown in the target bottom bar (always 0–8 ↔ 27–35 under “Legacy Swap Method”); cross-side switches have a 250 ms cooldown and input during it is ignored.
3. **Keybinds** – See “Default Controls” and “Controls” below.
4. **All original Double Hotbar features** – hold‑to‑swap, double‑tap window, sound effects, etc. remain fully functional.

### Layout

> Initial layout (also the layout under “Legacy Swap Method”; slot ranges are inventory indices):
> Top left 18–26 | Top right 9–17
> Bottom left 0–8 or 27–35 | Bottom right 27–35 or 0–8 (swapped with the active side)

- Under the default new logic, row swap or `Ctrl` + long press `R` only flips the display mapping of the **inactive column** without moving items (e.g. with the left side active, pressing `R` once makes the left column top 18–26 / bottom 0–8 and the right column top 27–35 / bottom 9–17).
- The active row (with the selection highlight) switches left/right as you scroll or use number keys, and crossing the border swaps items automatically. With “Highlight Active Hotbar” enabled, the background texture of the active bottom bar appears whiter.

### Default Controls

| Action | Key |
|------------------------------------------|------------------------------------------------|
| Swap entire rows (new logic only moves the active column; inactive column is visually flipped) | Short press `R` (configurable) |
| Swap single selected slot | Long press `R` (configurable) |
| Select active hotbar slot 1–9 | `1` – `9` |
| Switch to the other hotbar slot 1–9 | `Ctrl` (configurable) + `1` – `9` |
| Double-tap: active slot ↔ slot directly above | Double-tap `1` – `9` |
| Double-tap: switch to the other bar and swap its slot ↔ slot directly above | `Ctrl` (configurable) + double-tap `1` – `9` |
| Cycle the 18 bottom virtual slots (crossing sides swaps rows) | Mouse wheel |
| Modifier key (separate binding “Quad Hotbar Extra Hotbar Interact HotKey”) | Default `Ctrl` (configurable) |
| Swap only the real hotbar row | `Ctrl` (configurable) + short press `R` (configurable) |
| Flip the inactive column's two bars (physically swaps the two inventory rows under Legacy Swap Method) | `Ctrl` (configurable) + long press `R` (configurable) |

### Controls
- **Rebinding**: swap key `key.double_hotbar.swap` (default `R`, shown as “Swap Hotbars”) and modifier key `key.double_hotbar.modifier` (default `Ctrl`, shown as “Quad Hotbar Extra Hotbar Interact HotKey”); number keys and the vanilla save/load hotbar activators use their vanilla bindings. The modifier must be held at the moment `R` is pressed.
- **Number keys**: by default `1`–`9` select the active bar's corresponding slot, and `Ctrl` + `1`–`9` switch to the other bar's corresponding slot; enabling “Enable Legacy Number Keys” restores “number keys always select the left bar, `Ctrl` + number keys always select the right bar”.
- **Number key double-tap swap**: press the same number key with the same modifier state twice within `doubleTapWindow` (default 300 ms) to swap “that slot ↔ the slot directly above it”. With `Ctrl`, the first press switches to the other bar and the second press directly swaps that bar's slot with the one above (no bouncing back). Disabling `allowDoubleTap` disables all double-tap swaps.
- **“Directly above”** means the corresponding slot of the row **currently displayed** in the bar directly above in the same column: under the new logic it changes with flips/row swaps, while Legacy Swap Method keeps top-left 18–26 and top-right 9–17 fixed.
- **`R` options**: `holdToSwap=false` disables holding (every press of `R` swaps entire rows, `Ctrl` + long press is unavailable); `holdToSwapBar=true` swaps short-press/long-press behaviours; `holdTime` is the short/long press threshold (default 200 ms).
- **Creative mode**: while holding a vanilla save/load hotbar activator (default `C`/`X`, configurable) with a number key, the mod yields and vanilla saves/loads the real hotbar (0–8, the highlighted active column).
- **Spectator mode**: the mod does not take over; everything uses vanilla spectator menu / fly speed logic.
- **Double-row mode** (`quadHotbar=false`): keeps the original Double Hotbar behaviour — `R` swaps between the hotbar and the row set by `inventoryRow` (governed by `holdToSwap`, `holdToSwapBar`); double-tapping number `i` swaps slot `i` of the hotbar with slot `i` of that row. The left/right column entries in the table above do not apply to double-row mode.

### Installation
1. Install **Fabric Loader** for Minecraft 1.21.9–1.21.11.
2. Install **Fabric API** and **Cloth Config API**.
3. Place the Quad Hotbar `.jar` file into your `mods` folder.
4. Launch the game. If you have **Mod Menu**, you can access the configuration screen directly in-game.

### Configuration
The mod uses **Cloth Config** to provide an in‑game config screen (Mod Menu recommended) which has all configurables settings from original Double Hotbar mod. You can also manually edit `config/double_hotbar.json`(It shares the same config file with the original double hotbar mode).  
Key options:
- `quadHotbar` – Enable/disable the 2×2 quad layout.
- `inventoryRow` – Which inventory row to show in double‑bar mode.
- `shift` – Vertical position of the extra hotbars.
- `renderCrop` – Crop height of the secondary hotbar background.
- `holdToSwap` / `holdToSwapBar` / `holdTime` – `R` key behaviour (see “Controls”).
- `allowDoubleTap` / `doubleTapWindow` – Number-key double-tap swap toggle and window.
- `highlightActiveBar` – Highlight Active Hotbar: makes the active bottom bar's background texture appear whiter (disabled by default).
- `legacySwapMethod` – Legacy Swap Method: when enabled, row swap physically swaps both columns and `Ctrl` + long `R` physically swaps the two inventory rows; when disabled, only the active column is swapped and the inactive column is visually flipped (disabled by default).
- `legacyNumberKeys` – Enable Legacy Number Keys: when enabled, number keys always select the left bar and modifier+number keys always select the right bar; when disabled, number keys select the active bar and modifier+number keys switch to the other bar (disabled by default).
- `wooshVolume` – Volume of the swap sound.
- `reverseBars` – Swap main hotbar and extra row positions.
- `useSwapForHotbar` – Use `SWAP` instead of `PICKUP` for exchanges between the hotbar (0–8) and inventory rows (enabled by default); when disabled, three `PICKUP` clicks are used, and swaps between two inventory rows (only under Legacy Swap Method) always use three `PICKUP` clicks.
