package com.deruy.plugin.timeline;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 타임라인 CSV(날짜별)를 모아 시즌 기록을 만든다: 플레이어별 킬·데스·연속 킬·바운티·KOTH 점령·열차 파괴·하트,
 * 라이벌(서로 죽인 횟수), 날짜별 킬, 명장면 후보(시각 포함 → 녹화·영상 찾기용). 서버 상태를 건드리지 않는 순수 계산.
 */
public final class SeasonStats {

    /** 타임라인 한 줄 */
    public record Entry(String time, String type, String who, String detail) {
        String day() { return time.length() >= 10 ? time.substring(0, 10) : time; }
    }

    public static final class Player {
        public final String name;
        public int kills, deaths, bountyKills, kothCaptures, trainDestroys, bestStreak;
        public double heartMax = -1, heartNow = -1;
        int streak;
        String bestStreakEnd = "";
        final Map<String, Integer> weapons = new HashMap<>();
        Player(String name) { this.name = name; }
        public double kd() { return deaths == 0 ? kills : (double) kills / deaths; }
        /** MVP 점수: 킬 3 + 바운티 2 + KOTH 점령 2 + 열차 파괴 3 − 데스 1 */
        public int score() { return kills * 3 + bountyKills * 2 + kothCaptures * 2 + trainDestroys * 3 - deaths; }
        public String topWeapon() {
            Comparator<Map.Entry<String, Integer>> byCount = Map.Entry.comparingByValue();
            Comparator<Map.Entry<String, Integer>> byName = Map.Entry.comparingByKey();
            return weapons.entrySet().stream().max(byCount.thenComparing(byName.reversed())).map(Map.Entry::getKey).orElse("");
        }
    }

    public record Moment(String time, String what) {}

    private final Map<String, Player> players = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, Integer> pairKills = new HashMap<>();   // "A → B"
    private final Map<String, Integer> killsByDay = new TreeMap<>();
    private final Map<String, Integer> eventCounts = new TreeMap<>();
    private final List<Moment> moments = new ArrayList<>();
    private int totalKills, totalDeaths, entries;
    private String from = "", to = "";

    private static final Pattern ARROW = Pattern.compile("^(.+?) → (.+)$");
    private static final Pattern HEART = Pattern.compile("^(-?\\d+(?:\\.\\d+)?)\\s*→\\s*(-?\\d+(?:\\.\\d+)?)");

    // ------------------------------------------------------------------ 읽기

    /** dir 안의 YYYY-MM-DD.csv 중 [from, to] 범위(null 이면 끝 없음)를 날짜순으로 */
    public static SeasonStats load(Path dir, LocalDate from, LocalDate to) throws IOException {
        SeasonStats s = new SeasonStats();
        if (!Files.isDirectory(dir)) return s;
        List<Path> files;
        try (var list = Files.list(dir)) {
            files = list.filter(p -> p.getFileName().toString().matches("\\d{4}-\\d{2}-\\d{2}\\.csv"))
                    .filter(p -> {
                        LocalDate d = LocalDate.parse(p.getFileName().toString().substring(0, 10));
                        return (from == null || !d.isBefore(from)) && (to == null || !d.isAfter(to));
                    }).sorted().toList();
        }
        for (Path f : files) s.addAll(parse(Files.readAllLines(f, StandardCharsets.UTF_8)));
        return s;
    }

    /** CSV 줄 → 항목 (머리줄·BOM·빈 줄 무시, 엑셀 수식 방지 ' 제거) */
    public static List<Entry> parse(List<String> lines) {
        List<Entry> out = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.startsWith("﻿") ? raw.substring(1) : raw;
            if (line.isBlank() || line.startsWith("시각,")) continue;
            List<String> f = splitCsv(line);
            if (f.size() < 4) continue;
            out.add(new Entry(f.get(0), unguard(f.get(1)), unguard(f.get(2)), unguard(f.get(3))));
        }
        return out;
    }

    static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (q) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (c == '"') q = false;
                else cur.append(c);
            } else if (c == '"') q = true;
            else if (c == ',') { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(c);
        }
        out.add(cur.toString());
        return out;
    }

    private static String unguard(String s) {
        return s.length() > 1 && s.charAt(0) == '\'' && "=+-@".indexOf(s.charAt(1)) >= 0 ? s.substring(1) : s;
    }

    // ------------------------------------------------------------------계산

    public void addAll(List<Entry> list) { list.forEach(this::add); }

    public void add(Entry e) {
        entries++;
        if (from.isEmpty()) from = e.day();
        to = e.day();
        switch (e.type()) {
            case "KILL" -> {
                Matcher m = ARROW.matcher(e.who());
                if (!m.matches()) return;
                Player k = player(m.group(1)), v = player(m.group(2));
                totalKills++;
                if (totalKills == 1) moments.add(new Moment(e.time(), "첫 킬: " + k.name + " → " + v.name));
                k.kills++;
                k.weapons.merge(e.detail().isBlank() || e.detail().equals("AIR") ? "맨손" : e.detail(), 1, Integer::sum);
                k.streak++;
                if (k.streak > k.bestStreak) { k.bestStreak = k.streak; k.bestStreakEnd = e.time(); }
                if (k.streak == 3 || k.streak == 5 || k.streak == 10) moments.add(new Moment(e.time(), k.name + " " + k.streak + "연속 킬 (" + v.name + ")"));
                death(v);
                pairKills.merge(k.name + " → " + v.name, 1, Integer::sum);
                killsByDay.merge(e.day(), 1, Integer::sum);
            }
            case "DEATH" -> { if (!e.who().isBlank()) death(player(e.who())); }
            case "HEART" -> {
                Matcher m = HEART.matcher(e.detail());
                if (e.who().isBlank() || !m.find()) return;
                Player p = player(e.who());
                double after = Double.parseDouble(m.group(2));
                p.heartNow = after;
                p.heartMax = Math.max(p.heartMax, Math.max(after, Double.parseDouble(m.group(1))));
                if (after <= 0) moments.add(new Moment(e.time(), p.name + " 하트 0 (" + e.detail() + ")"));
            }
            case "BOUNTY_KILL" -> {
                Matcher m = ARROW.matcher(e.who());
                if (!m.matches()) return;
                player(m.group(1)).bountyKills++;
                moments.add(new Moment(e.time(), "바운티 처치: " + e.who() + " (" + e.detail() + ")"));
            }
            case "KOTH_CAPTURE" -> { if (!e.who().isBlank()) { player(e.who()).kothCaptures++; moments.add(new Moment(e.time(), "KOTH 점령: " + e.who() + " (" + e.detail() + ")")); } }
            case "TRANSPORT_DESTROYED" -> {
                if (!e.who().isBlank()) player(e.who()).trainDestroys++;
                moments.add(new Moment(e.time(), "열차 파괴: " + e.who() + " (" + e.detail() + ")"));
            }
            case "TRANSPORT_ARRIVED" -> moments.add(new Moment(e.time(), "열차 도착: " + e.who()));
            default -> { }
        }
        if (Set.of("KOTH_START", "RANDOM_EVENT_START", "SUPPLY_DROP", "TRANSPORT_START", "BOUNTY_KILL", "KOTH_CAPTURE", "REPLAY_SAVED").contains(e.type()))
            eventCounts.merge(label(e.type()), 1, Integer::sum);
    }

    private void death(Player p) {
        p.deaths++;
        totalDeaths++;
        p.streak = 0;
    }

    private Player player(String name) { return players.computeIfAbsent(name.trim(), Player::new); }

    private static String label(String type) {
        return switch (type) {
            case "KOTH_START" -> "KOTH";
            case "RANDOM_EVENT_START" -> "랜덤 이벤트";
            case "SUPPLY_DROP" -> "보급";
            case "TRANSPORT_START" -> "하트 운송전";
            case "BOUNTY_KILL" -> "바운티 처치";
            case "KOTH_CAPTURE" -> "KOTH 점령";
            case "REPLAY_SAVED" -> "저장된 녹화";
            default -> type;
        };
    }

    // ------------------------------------------------------------------ 결과

    public Collection<Player> players() { return players.values(); }
    public Player player0(String name) { return players.get(name); }
    public int totalKills() { return totalKills; }
    public int entries() { return entries; }
    public String from() { return from; }
    public String to() { return to; }

    public List<Player> ranked(Comparator<Player> by) {
        return players.values().stream().sorted(by.reversed().thenComparing(p -> p.name)).toList();
    }

    public List<Player> mvp() { return ranked(Comparator.comparingInt(Player::score)); }

    /** 서로 죽인 횟수 합이 많은 두 사람 (A ↔ B: A가 B를 n, B가 A를 m) */
    public List<String> rivals(int limit) {
        Map<String, int[]> pair = new HashMap<>();
        pairKills.forEach((k, n) -> {
            Matcher m = ARROW.matcher(k);
            if (!m.matches()) return;
            String a = m.group(1), b = m.group(2);
            boolean ab = a.compareToIgnoreCase(b) <= 0;
            String key = ab ? a + " ↔ " + b : b + " ↔ " + a;
            pair.computeIfAbsent(key, x -> new int[2])[ab ? 0 : 1] += n;
        });
        return pair.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, int[]>>comparingInt(e -> e.getValue()[0] + e.getValue()[1]).reversed().thenComparing(Map.Entry::getKey))
                .limit(limit)
                .map(e -> e.getKey() + " — " + e.getValue()[0] + " : " + e.getValue()[1])
                .toList();
    }

    /** 채팅용 짧은 요약 */
    public List<String> summary() {
        List<String> out = new ArrayList<>();
        out.add("§6§l── 시즌 기록 §7(" + (from.isEmpty() ? "기록 없음" : from + " ~ " + to) + ") §6§l──");
        if (players.isEmpty()) { out.add("§7집계할 기록이 없습니다."); return out; }
        out.add("§f킬 §e" + totalKills + " §7/ 사망 §e" + totalDeaths + " §7/ 기록 " + entries + "건");
        top(out, "MVP", mvp(), p -> p.score() + "점");
        top(out, "최다 킬", ranked(Comparator.comparingInt(p -> p.kills)), p -> p.kills + "킬");
        top(out, "최장 연속 킬", ranked(Comparator.comparingInt(p -> p.bestStreak)), p -> p.bestStreak + "연속");
        top(out, "KOTH 점령", ranked(Comparator.comparingInt(p -> p.kothCaptures)), p -> p.kothCaptures + "회");
        var r = rivals(1);
        if (!r.isEmpty()) out.add("§e라이벌 §f" + r.getFirst());
        return out;
    }

    private void top(List<String> out, String title, List<Player> list, java.util.function.Function<Player, String> v) {
        String s = list.stream().limit(3).filter(p -> !zero(v.apply(p))).map(p -> p.name + " §7" + v.apply(p) + "§f").collect(Collectors.joining(", "));
        if (!s.isEmpty()) out.add("§e" + title + " §f" + s);
    }

    public static String heartText(double h) { return h < 0 ? "-" : h == Math.rint(h) ? String.valueOf((long) h) : String.format(Locale.ROOT, "%.1f", h); }

    private static boolean zero(String v) { return v.matches("^0(\\.0+)?(\\D.*)?$"); }

    /** 대본·편집용 문서 */
    public String markdown() {
        StringBuilder b = new StringBuilder();
        b.append("# 시즌 기록 (").append(from.isEmpty() ? "기록 없음" : from + " ~ " + to).append(")\n\n");
        if (players.isEmpty()) return b.append("집계할 기록이 없습니다.\n").toString();
        b.append("- 킬 ").append(totalKills).append(" · 사망 ").append(totalDeaths).append(" · 타임라인 ").append(entries).append("건\n");
        if (!eventCounts.isEmpty())
            b.append("- ").append(eventCounts.entrySet().stream().map(e -> e.getKey() + " " + e.getValue() + "회").collect(Collectors.joining(" · "))).append("\n");
        b.append("\n## 부문별 1위\n\n");
        line(b, "MVP (킬3·바운티2·KOTH2·열차파괴3−데스1)", mvp(), p -> p.score() + "점");
        line(b, "최다 킬", ranked(Comparator.comparingInt(p -> p.kills)), p -> p.kills + "킬");
        line(b, "최고 K/D", ranked(Comparator.comparingDouble(Player::kd)), p -> String.format(Locale.ROOT, "%.2f", p.kd()));
        line(b, "최장 연속 킬", ranked(Comparator.comparingInt(p -> p.bestStreak)), p -> p.bestStreak + "연속 (" + p.bestStreakEnd + ")");
        line(b, "바운티 처치", ranked(Comparator.comparingInt(p -> p.bountyKills)), p -> p.bountyKills + "회");
        line(b, "KOTH 점령", ranked(Comparator.comparingInt(p -> p.kothCaptures)), p -> p.kothCaptures + "회");
        line(b, "열차 파괴", ranked(Comparator.comparingInt(p -> p.trainDestroys)), p -> p.trainDestroys + "회");
        line(b, "최다 사망", ranked(Comparator.comparingInt(p -> p.deaths)), p -> p.deaths + "회");

        b.append("\n## 플레이어별\n\n| 이름 | 킬 | 데스 | K/D | 연속 킬 | 바운티 | KOTH | 열차 파괴 | 최대 하트 | 마지막 하트 | 주무기 | MVP 점수 |\n|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (Player p : mvp())
            b.append("| ").append(p.name).append(" | ").append(p.kills).append(" | ").append(p.deaths).append(" | ")
                    .append(String.format(Locale.ROOT, "%.2f", p.kd())).append(" | ").append(p.bestStreak).append(" | ").append(p.bountyKills)
                    .append(" | ").append(p.kothCaptures).append(" | ").append(p.trainDestroys).append(" | ").append(heartText(p.heartMax))
                    .append(" | ").append(heartText(p.heartNow)).append(" | ").append(p.topWeapon()).append(" | ").append(p.score()).append(" |\n");

        var rv = rivals(5);
        if (!rv.isEmpty()) { b.append("\n## 라이벌 (서로 죽인 횟수)\n\n"); rv.forEach(r -> b.append("- ").append(r).append("\n")); }
        if (!killsByDay.isEmpty()) {
            b.append("\n## 날짜별 킬\n\n");
            killsByDay.forEach((d, n) -> b.append("- ").append(d).append(": ").append(n).append("\n"));
        }
        if (!moments.isEmpty()) {
            b.append("\n## 명장면 후보 (시각으로 녹화 파일을 찾으세요)\n\n");
            moments.stream().limit(200).forEach(m -> b.append("- ").append(m.time()).append(" — ").append(m.what()).append("\n"));
            if (moments.size() > 200) b.append("- …외 ").append(moments.size() - 200).append("건\n");
        }
        return b.toString();
    }

    private void line(StringBuilder b, String title, List<Player> list, java.util.function.Function<Player, String> v) {
        if (list.isEmpty()) return;
        Player p = list.getFirst();
        String val = v.apply(p);
        if (zero(val)) return;
        b.append("- **").append(title).append("**: ").append(p.name).append(" — ").append(val).append("\n");
    }

    /** 스프레드시트용 (UTF-8 BOM) */
    public String csv() {
        StringBuilder b = new StringBuilder("﻿이름,킬,데스,KD,연속킬,바운티,KOTH,열차파괴,최대하트,마지막하트,주무기,MVP점수\n");
        for (Player p : mvp())
            b.append(String.join(",", Timeline.csv(p.name), "" + p.kills, "" + p.deaths, String.format(Locale.ROOT, "%.2f", p.kd()), "" + p.bestStreak,
                    "" + p.bountyKills, "" + p.kothCaptures, "" + p.trainDestroys, p.heartMax < 0 ? "" : heartText(p.heartMax),
                    p.heartNow < 0 ? "" : heartText(p.heartNow), Timeline.csv(p.topWeapon()), "" + p.score())).append("\n");
        return b.toString();
    }
}
