package org.yinwu.beacon;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.yinwu.YinwuRaidPlugin;
import org.yinwu.config.BeaconConfig;
import org.yinwu.config.ConfigManager;
import org.yinwu.effect.DoomEffectManager;
import org.yinwu.enums.BeaconLevel;
import org.yinwu.gui.BeaconGUI;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 灾厄信标交互监听器
 * 处理玩家与灾厄信标的交互
 */
public class BeaconInteractionListener implements Listener {

    private final YinwuRaidPlugin plugin;
    private final InvertedBeaconDetector detector;
    private final DoomEffectManager effectManager;
    private final DisasterSeedManager seedManager;
    private final ConfigManager configManager;
    private final BeaconGUI beaconGUI;
    private final BeaconEnhancer enhancer;

    private static final int STAR_SLOT = BeaconGUI.MATERIAL_SLOT;

    public BeaconInteractionListener(YinwuRaidPlugin plugin, InvertedBeaconDetector detector, DoomEffectManager effectManager) {
        this.plugin = plugin;
        this.detector = detector;
        this.effectManager = effectManager;
        this.seedManager = new DisasterSeedManager(plugin);
        this.configManager = plugin.getConfigManager();
        this.beaconGUI = new BeaconGUI(plugin, this, configManager, seedManager);
        this.enhancer = new BeaconEnhancer(plugin, configManager, seedManager);
    }

    /** 注入 EnchantAPI（YinwuEnchant 联动） */
    public void setEnchantAPI(net.yinwu.lib.api.EnchantAPI enchantAPI) {
        this.seedManager.setEnchantAPI(enchantAPI);
    }

    @EventHandler
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        Player player = event.getPlayer();
        returnContents(player, player.getOpenInventory().getTopInventory());
    }

    // ==================== 事件：玩家交互 ====================

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.BEACON) return;

        Player player = event.getPlayer();
        Location beaconLocation = block.getLocation();

        Bukkit.getRegionScheduler().run(plugin, beaconLocation, (task) -> {
            handleBeaconInteraction(player, beaconLocation);
        });
    }

    private void handleBeaconInteraction(Player player, Location beaconLocation) {
        BeaconConfig beaconConfig = configManager.getBeaconConfig();

        if (!detector.isInvertedBeacon(beaconLocation)) return;

        if (configManager.isDebugEnabled()) {
            plugin.getLogger().info("§e[DEBUG] [BeaconInteractionListener] 玩家 " + player.getName() + " 右键点击信标，位置：" + beaconLocation);
        }

        if (ThreadLocalRandom.current().nextDouble() < 0.1) {
            plugin.getLogger().fine("信标交互：" + player.getName());
        }


        if (beaconConfig != null && !beaconConfig.isEnabled()) {
            sendActionBar(player, "§c[系统] §7灾厄信标功能已禁用");
            return;
        }

        if (!detector.hasContainerBelowBeacon(beaconLocation)) {
            sendActionBar(player, "§c§l❌ 灾厄信标结构不完整！");
            return;
        }

        boolean requireContainer = beaconConfig != null ? beaconConfig.isRequireContainer() : true;
        if (requireContainer) {
            Location belowLocation = beaconLocation.clone().subtract(0, 1, 0);
            Material belowMaterial = belowLocation.getBlock().getType();
            boolean isContainer = detector.getContainerTypes() != null &&
                                 detector.getContainerTypes().contains(belowMaterial);
            if (!isContainer) {
                plugin.getLogger().fine("检测到信标 B: " + beaconLocation);
                return;
            }
        }

        int beaconLevel = detector.getBeaconLevel(beaconLocation);

        if (configManager.isDebugEnabled()) {
            plugin.getLogger().info("§e[DEBUG] [BeaconInteractionListener] 玩家 " + player.getName() + " 信标等级: " + beaconLevel + "，位置：" + beaconLocation);
        }


        // Rule 6：openInventory / sendMessage 属玩家操作，派发到玩家线程（当前在信标区域线程）
        final int level = beaconLevel;
        player.getScheduler().run(plugin, (task) -> {
            if (!player.isOnline()) return;

            // 委托 BeaconGUI 打开界面（传入检测等级，按真实结构显示 ✓/✗）
            beaconGUI.openBeaconGUI(player, level, beaconLocation);

            if (!BeaconLevel.fromInt(level).isValid()) {
                player.sendMessage("§7━━━━━━━━━━━━━━━━");
                player.sendMessage("§c信标结构不完整，无法激活！");
                player.sendMessage("");
                player.sendMessage("§6【激活方法】");
                player.sendMessage("§f1. §b在信标下方 §e放置木桶");

                if (beaconConfig != null && beaconConfig.getLayers() != null) {
                    java.util.List<Integer> keys = new java.util.ArrayList<>(beaconConfig.getLayers().keySet());
                    keys.sort((a, b) -> a - b);

                    int step = 2;
                    for (Integer lv : keys) {
                        org.yinwu.config.LayerConfig layerConfig = beaconConfig.getLayers().get(lv);
                        if (layerConfig != null) {
                            String materialName = layerConfig.getMaterial();
                            int size = layerConfig.getSize();
                            String chineseName = getMaterialChineseName(materialName);
                            player.sendMessage("§f" + step + ". §b在信标上方 §e放置 " + size + "×" + size + " " + chineseName + " §7（激活 " + lv + " 级信标）");
                            step++;
                        }
                    }
                } else {
                    player.sendMessage("§f2. §b在信标上方 §e放置 3×3 铁块 §7（激活 1 级信标）");
                }

                player.sendMessage("§f" + 3 + ". §e完成后右键信标即可激活");
                player.sendMessage("");
                player.sendMessage("§c未检测到完整的结构层");
                player.sendMessage("§7━━━━━━━━━━━━━━━━");
            }
        }, null);
    }

    // ==================== 结构检测 ====================

    /** 检查信标位置是否为完整的灾厄信标结构 */
    public boolean isValidAltarStructure(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        return detector.isInvertedBeacon(loc) && detector.hasContainerBelowBeacon(loc);
    }

    /** 检查单个方块是否为预期材料 */
    private boolean checkCell(Block block, Material expected) {
        return block != null && block.getType() == expected;
    }

    // ==================== 激活逻辑 ====================

    /** BeaconGUI 调用的公开激活入口 */
    public void tryActivateBeacon(Player player, Inventory gui) {
        if (!(gui.getHolder() instanceof BeaconGUI.Session session)) return;
        if (plugin.getSpecialRaidListener().hasActiveRaid(player)) {
            sendActionBar(player, "§c⚠ 灾厄袭击正在进行中！");
            return;
        }
        Location beaconLoc = session.beacon();
        if (beaconLoc.getWorld() == null || !session.beginActivation()) return;

        Bukkit.getRegionScheduler().run(plugin, beaconLoc, task -> {
            int level = detector.getBeaconLevel(beaconLoc);
            player.getScheduler().run(plugin, pt -> {
                session.endActivation();
                if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != session
                        || player.getWorld() != beaconLoc.getWorld()
                        || plugin.getSpecialRaidListener().hasActiveRaid(player)) return;
                if (level <= 0) {
                    sendActionBar(player, "§c信标结构不完整，无法激活！");
                    return;
                }
                activate(player, gui, level, beaconLoc);
            }, null);
        });
    }

    /** BeaconGUI 按钮打开的灾厄强化入口 */
    public void openEnhancer(Player player) {
        enhancer.openEnhancementGUI(player);
    }

    private void activate(Player player, Inventory gui, int level, Location beaconLocation) {
        BeaconConfig config = configManager.getBeaconConfig();
        if (config == null || !config.isEnabled()) return;
        boolean easter = level == BeaconLevel.EASTER_EGG.getLevel();
        var activation = easter ? config.getEasterEggActivationConfig() : config.getActivationConfig();
        if (activation == null || activation.getAmount() <= 0) {
            sendActionBar(player, "§c请检查信标激活材料配置。");
            return;
        }
        ItemStack input = gui.getItem(STAR_SLOT);
        int cost = activation.getAmount();
        if (input == null || !input.getType().name().equalsIgnoreCase(activation.getMaterial())
                || input.getAmount() < cost) {
            sendActionBar(player, "§c需要 " + cost + " × " + activation.getDisplayName());
            return;
        }
        // 将余量保留在原槽位，关闭时原样归还（包括瓶子的等级等元数据）。
        ItemStack remainder = input.clone();
        remainder.setAmount(input.getAmount() - cost);
        gui.setItem(STAR_SLOT, remainder.getAmount() > 0 ? remainder : null);
        plugin.getSpecialRaidListener().setBeaconLocation(player, beaconLocation);
        giveDoomEffect(player, level, beaconLocation);
        if (player.getOpenInventory().getTopInventory().getHolder() == gui.getHolder()) player.closeInventory();
    }

    private void giveDoomEffect(Player player, int beaconLevel, Location beaconLocation) {
        BeaconConfig doomBeaconConfig = configManager.getBeaconConfig();

        java.util.Map<Integer, Integer> doomLevels = doomBeaconConfig != null ? doomBeaconConfig.getDoomLevels() : new java.util.HashMap<>();
        // 彩蛋信标（等级6）固定映射到灾厄等级6，确保触发彩蛋袭击
        int doomLevel = beaconLevel == BeaconLevel.EASTER_EGG.getLevel()
            ? BeaconLevel.EASTER_EGG.getLevel()
            : doomLevels.getOrDefault(beaconLevel, beaconLevel + 6);
        int duration = (doomBeaconConfig != null ? doomBeaconConfig.getDoomEffectDuration() : 300) * 20;

        effectManager.applyDoomEffect(player, beaconLevel, duration);

        if (BeaconLevel.fromInt(beaconLevel).isEasterEgg()) {
            startEasterEggGreenEffect(player, duration);
        }

        int broadcastRadius = 100;

        sendActionBar(player, "§6[灾厄信标] §e你获得了 §4灾厄 §e效果！等级：" + doomLevel);

        if (beaconLocation != null) {
            broadcastActionBar(beaconLocation, broadcastRadius, "§6[灾厄信标] §e附近的玩家获得了 §4灾厄 §e效果！等级：" + doomLevel);
        }
    }

    private void startEasterEggGreenEffect(Player player, int duration) {
        UUID playerUuid = player.getUniqueId();

        player.addPotionEffect(new org.bukkit.potion.PotionEffect(
            org.bukkit.potion.PotionEffectType.NIGHT_VISION,
            duration,
            0,
            false,
            false,
            true
        ));

        plugin.getLogger().fine(String.format("§d✨ [彩蛋视觉] 已为玩家 %s 启动绿色视觉效果！", player.getName()));

        player.getScheduler().run(plugin, regionTask -> {
            try {
                Location eyeLoc = player.getEyeLocation();
                java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();

                int particleCount = 20;
                for (int i = 0; i < particleCount; i++) {
                    double angle = random.nextDouble() * 2 * Math.PI;
                    double distance = 1.0 + random.nextDouble() * 2.0;

                    int x = (int) (eyeLoc.getBlockX() + Math.cos(angle) * distance);
                    int z = (int) (eyeLoc.getBlockZ() + Math.sin(angle) * distance);
                    int y = eyeLoc.getBlockY() + random.nextInt(3) - 1;

                    Location particleLoc = new Location(player.getWorld(), x + 0.5, y, z + 0.5);

                    player.getWorld().spawnParticle(
                        org.bukkit.Particle.DUST,
                        particleLoc,
                        1,
                        0.0f, 0.0f, 0.0f,
                        0.0f,
                        new org.bukkit.Particle.DustOptions(
                            org.bukkit.Color.fromRGB(0, 255, 0),
                            1.0f
                        )
                    );
                }
            } catch (Exception e) {
                plugin.getLogger().warning("§e⚠ 生成绿色粒子失败：" + e.getMessage());
            }
        }, null);
    }

    // ==================== 事件：阻止铁砧修改灾厄强化物品 ====================

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST)
    public void onAnvilPrepare(PrepareAnvilEvent event) {
        ItemStack result = event.getResult();

        if (result != null && result.hasItemMeta()) {
            ItemMeta meta = result.getItemMeta();
            if (meta != null) {
                org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "disaster_enhanced");
                byte isEnhanced = meta.getPersistentDataContainer().getOrDefault(
                    key,
                    org.bukkit.persistence.PersistentDataType.BYTE,
                    (byte) 0
                );

                if (isEnhanced == 1) {
                    event.setResult(new ItemStack(Material.AIR));
                    for (org.bukkit.entity.HumanEntity viewer : event.getViewers()) {
                        if (viewer instanceof Player) {
                            Player p = (Player) viewer;
                            p.sendMessage("§c❌ 该物品已被灾厄强化，无法通过铁砧修改！");
                        }
                    }
                }
            }
        }
    }

    /** 必须按容器实例识别。标题可以与玩家自己的箱子重名。 */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        boolean beacon = top.getHolder() instanceof BeaconGUI.Session;
        if (!beacon && !(top.getHolder() instanceof BeaconEnhancer.EnchantGUIHolder)) return;

        int slot = event.getRawSlot();
        if (event.getAction() == org.bukkit.event.inventory.InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }
        if (slot < 0) return;
        if (slot >= top.getSize()) {
            if (!event.isShiftClick()) return;
            event.setCancelled(true);
            ItemStack input = event.getCurrentItem();
            if (input == null || input.getType().isAir()) return;
            int dest = beacon ? STAR_SLOT : enhancer.isValidSeed(input)
                    ? BeaconEnhancer.INPUT_BOOK_SLOT : BeaconEnhancer.INPUT_TOOL_SLOT;
            if (top.getItem(dest) == null && accepts(beacon, dest, input)) {
                top.setItem(dest, input.clone());
                event.setCurrentItem(null);
            }
            return;
        }

        boolean input = beacon ? slot == STAR_SLOT
                : slot == BeaconEnhancer.INPUT_TOOL_SLOT || slot == BeaconEnhancer.INPUT_BOOK_SLOT;
        if (input) {
            if (event.getClick() == org.bukkit.event.inventory.ClickType.NUMBER_KEY
                    || event.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND
                    || !accepts(beacon, slot, event.getCursor())) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (!event.isLeftClick() && !event.isRightClick()) return;
        if (beacon) beaconGUI.handleClick(player, slot, top);
        else if (slot == BeaconEnhancer.OUTPUT_SLOT) enhancer.handleOutputSlotClick(player, top);
    }

    private boolean accepts(boolean beacon, int slot, ItemStack item) {
        if (item == null || item.getType().isAir()) return true;
        if (!beacon) {
            return slot == BeaconEnhancer.INPUT_BOOK_SLOT ? enhancer.isValidSeed(item)
                    : enhancer.isEnchantableItem(item) && item.getAmount() == 1;
        }
        BeaconConfig config = configManager.getBeaconConfig();
        if (config == null) return false;
        var normal = config.getActivationConfig();
        var easter = config.getEasterEggActivationConfig();
        String type = item.getType().name();
        return (normal != null && type.equalsIgnoreCase(normal.getMaterial()))
                || (easter != null && type.equalsIgnoreCase(easter.getMaterial()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        boolean beacon = top.getHolder() instanceof BeaconGUI.Session;
        if (!beacon && !(top.getHolder() instanceof BeaconEnhancer.EnchantGUIHolder)) return;
        for (var pair : event.getNewItems().entrySet()) {
            int slot = pair.getKey();
            if (slot >= top.getSize()) continue;
            boolean input = beacon ? slot == STAR_SLOT
                    : slot == BeaconEnhancer.INPUT_TOOL_SLOT || slot == BeaconEnhancer.INPUT_BOOK_SLOT;
            if (!input || !accepts(beacon, slot, pair.getValue())) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) returnContents(player, event.getInventory());
    }

    private void returnContents(Player player, Inventory gui) {
        if (gui.getHolder() instanceof BeaconGUI.Session) BeaconEnhancer.returnSlot(player, gui, STAR_SLOT);
        else if (gui.getHolder() instanceof BeaconEnhancer.EnchantGUIHolder) enhancer.handleGuiClose(player, gui);
    }

    // ==================== 辅助方法 ====================

    private void sendActionBar(Player player, String message) {
        if (!player.isOnline()) return;

        // Rule 6：派发到玩家线程（避免跨线程读取 player.getLocation()）
        player.getScheduler().run(plugin, (task) -> {
            if (!player.isOnline()) return;
            try {
                player.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(message));

                player.getScheduler().runDelayed(plugin, (clearTask) -> {
                    if (player.isOnline()) {
                        player.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(""));
                    }
                }, null, 60L);
            } catch (Exception e) {
                plugin.getLogger().fine("§e⚠ 发送 ActionBar 失败：" + e.getMessage());
            }
        }, null);
    }

    private void broadcastActionBar(Location center, double radius, String message) {
        if (center == null || center.getWorld() == null) return;

        Bukkit.getRegionScheduler().run(plugin, center, (task) -> {
            try {
                for (org.bukkit.entity.Entity entity : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
                    if (entity instanceof Player) {
                        sendActionBar((Player) entity, message);
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().fine("§e⚠ 广播 ActionBar 失败：" + e.getMessage());
            }
        });
    }

    /** 获取方块材料的中文名称 */
    private String getMaterialChineseName(String materialName) {
        switch (materialName.toUpperCase()) {
            case "NETHERITE_BLOCK": return "下界合金块";
            case "DIAMOND_BLOCK":   return "钻石块";
            case "GOLD_BLOCK":      return "金块";
            case "IRON_BLOCK":      return "铁块";
            case "BARREL":          return "木桶";
            case "CHEST":           return "箱子";
            case "TRAPPED_CHEST":   return "陷阱箱";
            case "SHULKER_BOX":     return "潜影盒";
            default:
                try {
                    Material material = Material.valueOf(materialName.toUpperCase());
                    return material.name().replace("_", "");
                } catch (IllegalArgumentException e) {
                    return materialName;
                }
        }
    }
}
