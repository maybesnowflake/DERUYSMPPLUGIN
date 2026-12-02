package com.deruy.plugin.misc;

import com.deruy.plugin.DeruyPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.function.BiConsumer;

/**
 * /deruy menu — 관리자 명령을 상자 메뉴로. 버튼은 기존 명령을 그 관리자 이름으로 실행하므로 권한 확인·메시지·기록은 명령과 같다.
 * 페이지: 메인(이벤트·시스템) / 플레이어(하트 조정).
 */
public final class AdminMenu implements Listener {
    private final DeruyPlugin plugin;

    public AdminMenu(DeruyPlugin plugin) { this.plugin = plugin; }

    /** 메뉴 화면 표시용. 열린 인벤토리가 우리 것인지 이걸로 구분 */
    static final class Screen implements InventoryHolder {
        final String page;
        final Map<Integer, BiConsumer<Player, ClickType>> actions = new HashMap<>();
        Inventory inv;
        Screen(String page) { this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    public void open(Player p) { openMain(p); }

    // ------------------------------------------------------------------ 메인

    private void openMain(Player p) {
        Screen s = new Screen("main");
        s.inv = Bukkit.createInventory(s, 54, Component.text("DERUY 관리", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        var koth = plugin.getKothManager();
        var skoth = plugin.getSuperKothManager();
        var sd = plugin.getSupplyDropManager();
        var ssd = plugin.getSuperSupplyDropManager();
        var re = plugin.getRandomEventManager();
        var q = plugin.getQuestionTimeManager();
        var bounty = plugin.getBountyManager();
        var bingo = plugin.getBingoManager();
        var ls = plugin.getLifeStealManager();

        // 1줄: 이벤트 진행
        toggle(s, 10, Material.GOLDEN_HELMET, "KOTH", koth.isRunning(), "koth start", "koth stop");
        toggle(s, 11, Material.NETHERITE_HELMET, "슈퍼 KOTH", skoth.isRunning(), "superkoth start", "superkoth stop");
        toggle(s, 12, Material.CHEST, "보급 (자동)", sd.isRunning(), "supplydrop start", "supplydrop stop");
        button(s, 13, Material.CHEST_MINECART, "보급 지금 떨어뜨리기", List.of("§7/supplydrop force"), cmd("supplydrop force"));
        toggle(s, 14, Material.ENDER_CHEST, "슈퍼 보급 (자동)", ssd.isRunning(), "supersupplydrop start", "supersupplydrop stop");
        button(s, 15, Material.SHULKER_BOX, "슈퍼 보급 지금", List.of("§7/supersupplydrop force"), cmd("supersupplydrop force"));
        toggle(s, 16, Material.TARGET, "바운티", bounty.isRunning(), "bounty start", "bounty stop");

        // 2줄: 랜덤·질문·빙고
        String active = re.isDrawing() ? "§6추첨 중" : re.getActive() == null ? "§7진행 없음" : "§c" + re.getActive();
        toggle(s, 19, Material.CLOCK, "랜덤 이벤트 자동 예약", re.isSchedulerEnabled(), "randomevent start", "randomevent stop");
        button(s, 20, Material.FIREWORK_ROCKET, "랜덤 이벤트 지금 추첨", List.of("§7지금: " + active, "§7/randomevent force random"), cmd("randomevent force random"));
        toggle(s, 21, Material.WRITABLE_BOOK, "질문타임 예약", q.isEnabled(), "questiontime start", "questiontime stop");
        button(s, 22, Material.BOOK, "질문 지금 내기", List.of("§7/questiontime force"), cmd("questiontime force"));
        toggle(s, 23, Material.FILLED_MAP, "빙고", bingo.isRunning(), "bingo start", "bingo stop");
        toggle(s, 24, Material.RED_DYE, "라이프스틸", ls.isSystemEnabled(), "lifesteal toggle", "lifesteal toggle");
        button(s, 25, Material.MINECART, "하트 운송전", List.of("§7" + (plugin.getTransportManager() == null ? "설정 오류" : plugin.getTransportManager().status()),
                "§7노선 시작·정지는 §f/transport help §7참고"), (pl, c) -> { pl.closeInventory(); pl.performCommand("transport help"); });

        // 3줄: 기록·녹화
        button(s, 28, Material.COMPASS, "전체 상태", List.of("§7/deruy status"), (pl, c) -> { pl.closeInventory(); pl.performCommand("deruy status"); });
        button(s, 29, Material.PAPER, "오늘 타임라인", List.of("§7/deruy timeline"), (pl, c) -> { pl.closeInventory(); pl.performCommand("deruy timeline"); });
        button(s, 30, Material.GOLDEN_APPLE, "시즌 기록 만들기", List.of("§7지금까지 타임라인 전체를 집계해", "§7stats 폴더에 문서·표로 저장", "§7/deruy stats"),
                (pl, c) -> { pl.closeInventory(); pl.performCommand("deruy stats"); });
        var rs = plugin.getReplayService();
        button(s, 31, Material.ENDER_EYE, "서버 녹화", List.of(rs == null ? "§7꺼짐" : "§7버퍼 " + rs.memoryBytes() / 1024 / 1024 + "MB", "§7클릭: 상태 / 우클릭: 최근 파일"),
                (pl, c) -> { pl.closeInventory(); pl.performCommand(c.isRightClick() ? "deruy replay list" : "deruy replay status"); });

        // 4줄: 플레이어
        button(s, 40, Material.PLAYER_HEAD, "플레이어 하트 조정", List.of("§7접속 중인 플레이어 목록"), (pl, c) -> openPlayers(pl));
        button(s, 49, Material.BARRIER, "닫기", List.of(), (pl, c) -> pl.closeInventory());
        fill(s.inv);
        p.openInventory(s.inv);
    }

    // ------------------------------------------------------------------ 플레이어

    private void openPlayers(Player viewer) {
        Screen s = new Screen("players");
        s.inv = Bukkit.createInventory(s, 54, Component.text("하트 조정", NamedTextColor.DARK_RED, TextDecoration.BOLD));
        var ls = plugin.getLifeStealManager();
        List<Player> list = Online.players().stream().map(p -> (Player) p).sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).limit(45).toList();
        int slot = 0;
        for (Player target : list) {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta m) {
                m.setOwningPlayer(target);
                head.setItemMeta(m);
            }
            double hearts = ls.getHearts(target);
            String name = target.getName();
            decorate(head, "§f" + name, List.of("§c하트 §f" + com.deruy.plugin.timeline.SeasonStats.heartText(hearts),
                    "§7좌클릭: +1 하트", "§7우클릭: −1 하트", "§7쉬프트+클릭: 정보"));
            s.inv.setItem(slot, head);
            s.actions.put(slot, (pl, c) -> {
                if (c.isShiftClick()) { pl.closeInventory(); pl.performCommand("heart info " + name); return; }
                pl.performCommand((c.isRightClick() ? "heart remove " : "heart add ") + name + " 1");
                Bukkit.getScheduler().runTask(plugin, () -> { if (pl.isOnline()) openPlayers(pl); });
            });
            slot++;
        }
        if (list.isEmpty()) decorate(s.inv, 22, Material.GRAY_DYE, "§7접속 중인 플레이어가 없습니다", List.of());
        button(s, 49, Material.ARROW, "뒤로", List.of(), (pl, c) -> openMain(pl));
        fill(s.inv);
        viewer.openInventory(s.inv);
    }

    // ------------------------------------------------------------------ 버튼

    private BiConsumer<Player, ClickType> cmd(String command) {
        return (pl, c) -> {
            pl.performCommand(command);
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (pl.isOnline() && pl.getOpenInventory().getTopInventory().getHolder() instanceof Screen) openMain(pl); }, 2);
        };
    }

    private void toggle(Screen s, int slot, Material icon, String name, boolean on, String startCmd, String stopCmd) {
        button(s, slot, icon, (on ? "§a" : "§7") + name + (on ? " §a● 켜짐" : " §8○ 꺼짐"),
                List.of("§7클릭: " + (on ? "끄기 §f/" + stopCmd : "켜기 §f/" + startCmd)), cmd(on ? stopCmd : startCmd));
        if (on) {
            ItemStack it = s.inv.getItem(slot);
            if (it != null) { var m = it.getItemMeta(); m.setEnchantmentGlintOverride(true); it.setItemMeta(m); }
        }
    }

    private void button(Screen s, int slot, Material icon, String name, List<String> lore, BiConsumer<Player, ClickType> action) {
        decorate(s.inv, slot, icon, name.startsWith("§") ? name : "§e" + name, lore);
        s.actions.put(slot, action);
    }

    private static void decorate(Inventory inv, int slot, Material icon, String name, List<String> lore) {
        ItemStack it = new ItemStack(icon);
        decorate(it, name, lore);
        inv.setItem(slot, it);
    }

    @SuppressWarnings("deprecation")
    private static void decorate(ItemStack it, String name, List<String> lore) {
        var m = it.getItemMeta();
        m.setDisplayName(name);
        m.setLore(lore);
        m.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        it.setItemMeta(m);
    }

    private static void fill(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++)
            if (inv.getItem(i) == null) decorate(inv, i, Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
    }

    // ------------------------------------------------------------------ 클릭 처리

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Screen s)) return;
        e.setCancelled(true); // 아이템을 꺼내거나 넣지 못하게 (내 인벤토리 쪽 쉬프트 클릭 포함)
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (!p.hasPermission("deruy.admin")) { p.closeInventory(); return; }
        var action = s.actions.get(e.getRawSlot());
        ClickType click = e.getClick();
        // 마우스 좌·우(쉬프트 포함)만. 숫자키·F·Q·더블클릭 등은 무시 (하트가 실수로 바뀌지 않게)
        if (action == null || !(click == ClickType.LEFT || click == ClickType.RIGHT || click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT)) return;
        // 인벤토리 이벤트 안에서 다른 창을 열거나 닫지 않도록 다음 틱에
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) action.accept(p, click); });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Screen) e.setCancelled(true);
    }
}
