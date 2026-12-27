package org.yinwu.beacon;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.yinwu.YinwuRaidPlugin;
import org.yinwu.config.ConfigManager;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.Arrays;

/**
 * 灾厄强化 GUI 逻辑
 * 管理灾厄强化的界面展示、种子应用和星级计算
 */
public class BeaconEnhancer {

    private final YinwuRaidPlugin plugin;
    private final ConfigManager configManager;
    private final DisasterSeedManager seedManager;

    // 显示槽位
    public static final int DISPLAY_TOOL_SLOT = 20;
    public static final int DISPLAY_BOOK_SLOT = 22;
    public static final int DISPLAY_PREVIEW_SLOT = 24;

    // 操作槽位
    public static final int INPUT_TOOL_SLOT = 29;
    public static final int INPUT_BOOK_SLOT = 31;
    public static final int OUTPUT_SLOT = 33;

    private static final String ENCHANT_GUI_TITLE = "§6§l灾厄强化";

    private static final Material[] DISPLAY_ITEMS = {
        Material.NETHERITE_PICKAXE,
        Material.NETHERITE_SWORD,
        Material.NETHERITE_CHESTPLATE,
        Material.NETHERITE_HELMET,
        Material.BOW,
        Material.TRIDENT
    };

    // 会话归属于具体容器。只有实际完成结算后，输出槽才是可领取的物品。
    public static final class EnchantGUIHolder implements InventoryHolder {
        private Inventory inventory;
        private boolean completed;
        private boolean closed;
        private ScheduledTask displayTask;
        private int displayIndex;

        @Override public Inventory getInventory() { return inventory; }
    }

    public BeaconEnhancer(YinwuRaidPlugin plugin, ConfigManager configManager, DisasterSeedManager seedManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.seedManager = seedManager;
    }

    // ==================== GUI 开启 ====================

    /**
     * 打开灾厄强化 GUI
     */
    public void openEnhancementGUI(Player player) {
        Inventory gui = createEnchantGUI();
        if (player.openInventory(gui) == null || player.getOpenInventory().getTopInventory().getHolder() != gui.getHolder()) return;
        startDisplayUpdate(player, gui);
        sendActionBar(player, "§a✓ 已切换到灾厄强化界面");
    }

    /**
     * 打开彩蛋级灾厄强化 GUI
     */
    public void openEasterEggEnhancementGUI(Player player) {
        openEnhancementGUI(player);
    }

    // ==================== 输出槽处理 ====================

    /**
     * 处理输出槽点击：取出物品或执行强化
     */
    public void handleOutputSlotClick(Player player, Inventory gui) {
        if (!(gui.getHolder() instanceof EnchantGUIHolder holder) || holder.closed) return;
        if (holder.completed) {
            holder.completed = false;
            returnSlot(player, gui, OUTPUT_SLOT);
            gui.setItem(OUTPUT_SLOT, createDefaultPreview());
            return;
        }
        performEnhancement(player, gui, holder);
    }

    /** 关闭时只归还真实物品，先清槽，确保重复 close / quit 只处理一次。 */
    public void handleGuiClose(Player player, Inventory gui) {
        if (!(gui.getHolder() instanceof EnchantGUIHolder holder) || holder.closed) return;
        holder.closed = true;
        if (holder.displayTask != null) holder.displayTask.cancel();
        returnSlot(player, gui, INPUT_TOOL_SLOT);
        returnSlot(player, gui, INPUT_BOOK_SLOT);
        if (holder.completed) {
            holder.completed = false;
            returnSlot(player, gui, OUTPUT_SLOT);
        }
    }

    static void returnSlot(Player player, Inventory gui, int slot) {
        ItemStack item = gui.getItem(slot);
        if (item == null || item.getType().isAir()) return;
        gui.setItem(slot, null);
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
    }

    // ==================== 公共辅助方法 ====================

    /**
     * 检查物品是否可附魔
     */
    public boolean isEnchantableItem(ItemStack item) {
        if (item == null) return false;
        Material type = item.getType();
        return type.name().endsWith("_HELMET")
            || type.name().endsWith("_CHESTPLATE")
            || type.name().endsWith("_LEGGINGS")
            || type.name().endsWith("_BOOTS")
            || type.name().endsWith("_SWORD")
            || type.name().endsWith("_PICKAXE")
            || type.name().endsWith("_AXE")
            || type.name().endsWith("_SHOVEL")
            || type.name().endsWith("_HOE")
            || type == Material.BOW
            || type == Material.CROSSBOW
            || type == Material.TRIDENT
            || type == Material.FISHING_ROD
            || type == Material.SHIELD
            || type == Material.ELYTRA || type == Material.MACE || type == Material.SHEARS
            || type == Material.FLINT_AND_STEEL || type == Material.BRUSH;
    }

    /**
     * 检查是否为灾厄之种
     */
    public boolean isValidSeed(ItemStack item) {
        return seedManager.seedKey(item) != null;
    }

    /**
     * 发送 ActionBar 消息（Folia 兼容）
     */
    public void sendActionBar(Player player, String message) {
        if (!player.isOnline()) return;
        player.getScheduler().run(plugin, (task) -> {
            if (!player.isOnline()) return;
            try {
                player.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(message));
                player.getScheduler().runDelayed(plugin, (clearTask) -> {
                    if (player.isOnline()) {
                        player.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(""));
                    }
                }, null, 60L);
            } catch (Exception e) {
                plugin.getLogger().fine("§e⚠ 发送 ActionBar 失败：" + e.getMessage());
            }
        }, null);
    }

    // ==================== 内部：GUI 创建 ====================

    /**
     * 创建强化 GUI（使用独立的 InventoryHolder）
     */
    private Inventory createEnchantGUI() {
        EnchantGUIHolder holder = new EnchantGUIHolder();
        Inventory gui = Bukkit.createInventory(holder, 54, ENCHANT_GUI_TITLE);
        holder.inventory = gui;

        ItemStack purple = pane(Material.PURPLE_STAINED_GLASS_PANE);
        ItemStack brightPurple = pane(Material.MAGENTA_STAINED_GLASS_PANE);
        ItemStack yellow = pane(Material.YELLOW_STAINED_GLASS_PANE);

        // 紫色主题背景
        for (int i = 0; i < 54; i++) {
            gui.setItem(i, purple);
        }
        // 顶部/底部装饰条（亮紫）
        for (int i = 0; i < 9; i++) gui.setItem(i, brightPurple);
        for (int i = 45; i < 54; i++) gui.setItem(i, brightPurple);
        // 输入/输出行两侧黄色点缀，突出工作台区域
        gui.setItem(28, yellow);
        gui.setItem(30, yellow);
        gui.setItem(32, yellow);

        gui.setItem(DISPLAY_TOOL_SLOT, createDisplayItem(Material.NETHERITE_PICKAXE, "§d§l示例工具"));
        gui.setItem(DISPLAY_BOOK_SLOT, createDisplayItem(Material.WRITTEN_BOOK, "§d§l灾厄之种"));
        gui.setItem(DISPLAY_PREVIEW_SLOT, createDisplayItem(Material.ANVIL, "§d§l强化预览"));

        gui.setItem(INPUT_TOOL_SLOT, null);
        gui.setItem(INPUT_BOOK_SLOT, null);
        gui.setItem(OUTPUT_SLOT, createDefaultPreview());

        return gui;
    }

    private ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) { meta.setDisplayName(" "); item.setItemMeta(meta); }
        return item;
    }

    // ==================== 内部：显示管理 ====================

    /**
     * 启动自动切换显示轮播
     */
    private void startDisplayUpdate(Player player, Inventory gui) {
        EnchantGUIHolder holder = (EnchantGUIHolder) gui.getHolder();
        holder.displayTask = player.getScheduler().runAtFixedRate(plugin, task -> {
            if (holder.closed || player.getOpenInventory().getTopInventory().getHolder() != gui.getHolder()) {
                task.cancel();
                return;
            }
            holder.displayIndex = (holder.displayIndex + 1) % DISPLAY_ITEMS.length;
            gui.setItem(DISPLAY_TOOL_SLOT, createDisplayItem(DISPLAY_ITEMS[holder.displayIndex], "§d§l示例物品"));
        }, null, 1L, 20L);
    }

    // 结果在副本上计算。材料和装备只有在返回有效结果后才消耗。
    private void performEnhancement(Player player, Inventory gui, EnchantGUIHolder holder) {
        ItemStack toolItem = gui.getItem(INPUT_TOOL_SLOT);
        ItemStack seedItem = gui.getItem(INPUT_BOOK_SLOT);

        if (!isEnchantableItem(toolItem) || toolItem.getAmount() != 1 || !isValidSeed(seedItem)) {
            sendActionBar(player, "§c⚠ 请先放入物品和灾厄之种！");
            return;
        }

        // 检查强化上限
        if (!seedManager.canEnhance(toolItem)) {
            // 保留操作按钮，允许更换装备后再次尝试。
            sendActionBar(player, "§c⚠ 该物品已强化至上限！");
            return;
        }

        // 执行强化
        ItemStack result = seedManager.performEnhancement(toolItem.clone(), seedItem);
        if (result == null) {
            sendActionBar(player, "§c⚠ 强化失败或无可用属性！");
            return;
        }

        ItemStack marked = addEnhancementMarker(result);
        ItemStack remainder = seedItem.getAmount() > 1 ? seedItem.clone() : null;
        if (remainder != null) remainder.setAmount(seedItem.getAmount() - 1);
        gui.setItem(INPUT_TOOL_SLOT, null);
        gui.setItem(INPUT_BOOK_SLOT, remainder);
        gui.setItem(OUTPUT_SLOT, marked);
        holder.completed = true;
        sendActionBar(player, "§a✓ 强化成功！请点击取出。");
    }

    // ==================== 内部：辅助方法 ====================

    /**
     * 创建显示物品
     */
    private ItemStack createDisplayItem(Material material, String displayName) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(LegacyComponentSerializer.legacySection().deserialize(displayName));
            item.setItemMeta(meta);
        }
        return item;
    }


    /**
     * 创建默认强化预览占位符
     */
    private ItemStack createDefaultPreview() {
        ItemStack placeholder = new ItemStack(Material.ANVIL);
        ItemMeta meta = placeholder.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("§a§l点击强化");
            meta.setLore(Arrays.asList(
                "§7━━━━━━━━━━━━━━━━",
                "§7放入单件装备和灾厄之种",
                "§e点击强化，成功后再次点击领取",
                "§7关闭界面会归还物品",
                "§7━━━━━━━━━━━━━━━━"
            ));
            placeholder.setItemMeta(meta);
        }
        return placeholder;
    }

    /**
     * 添加灾厄强化 PDC 标记
     */
    private ItemStack addEnhancementMarker(ItemStack item) {
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "disaster_enhanced");
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(key,
                org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

}
