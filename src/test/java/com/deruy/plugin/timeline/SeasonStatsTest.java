package com.deruy.plugin.timeline;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SeasonStatsTest {
    private static final String BOM = "﻿";

    private static List<String> day1() {
        return List.of(
                BOM + Timeline.HEADER,
                "2026-11-20 20:00:00,KILL,A → B,NETHERITE_SWORD,world,0,64,0",
                "2026-11-20 20:01:00,KILL,A → C,NETHERITE_SWORD,world,0,64,0",
                "2026-11-20 20:02:00,KILL,A → B,MACE,world,0,64,0",
                "2026-11-20 20:03:00,KILL,B → A,BOW,world,0,64,0",
                "2026-11-20 20:04:00,DEATH,C,LAVA,world,0,64,0",
                "2026-11-20 20:05:00,HEART,B,10.0 → 9.0 (KILLED),world,0,64,0",
                "2026-11-20 20:06:00,KOTH_CAPTURE,C,KOTH-mid,world,0,64,0",
                "2026-11-20 20:07:00,BOUNTY_KILL,B → A,\"서버, 전체 타겟\",world,0,64,0",
                "2026-11-20 20:08:00,TRANSPORT_DESTROYED,C,남은 보물 3개 흩어짐,world,0,64,0",
                "2026-11-20 20:09:00,RANDOM_EVENT_START,SHIELD_BAN,방패 금지 (300초),,,,");
    }

    @Test void countsKillsDeathsStreaksAndRivals() {
        SeasonStats s = new SeasonStats();
        s.addAll(SeasonStats.parse(day1()));
        var a = s.player0("A"); var b = s.player0("B"); var c = s.player0("C");
        assertEquals(3, a.kills); assertEquals(1, a.deaths); assertEquals(3, a.bestStreak);
        assertEquals(1, b.kills); assertEquals(2, b.deaths); assertEquals(1, b.bountyKills);
        assertEquals(2, c.deaths); assertEquals(1, c.kothCaptures); assertEquals(1, c.trainDestroys);
        assertEquals("NETHERITE_SWORD", a.topWeapon());
        assertEquals(9.0, b.heartNow); assertEquals(10.0, b.heartMax);
        assertEquals("A ↔ B — 2 : 1", s.rivals(1).getFirst());
        assertEquals("A", s.mvp().getFirst().name, "A: 킬3×3 − 데스1 = 8");
        assertEquals(4, s.totalKills());
        assertEquals("2026-11-20", s.from());
    }

    @Test void quotedCommasAndFormulaGuardAreRead() {
        var e = SeasonStats.parse(List.of("2026-11-20 20:00:00,KILL,'=X → Y,\"a,\"\"b\"\"\",w,1,2,3"));
        assertEquals("=X → Y", e.getFirst().who());
        assertEquals("a,\"b\"", e.getFirst().detail());
    }

    @Test void writesDocumentAndFiltersDates(@TempDir Path dir) throws Exception {
        Files.write(dir.resolve("2026-11-20.csv"), day1(), StandardCharsets.UTF_8);
        Files.write(dir.resolve("2026-11-21.csv"), List.of(BOM + Timeline.HEADER, "2026-11-21 10:00:00,KILL,C → A,AIR,world,0,0,0"), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("notes.txt"), "무시");
        var all = SeasonStats.load(dir, null, null);
        assertEquals(5, all.totalKills());
        assertEquals("2026-11-21", all.to());
        var only21 = SeasonStats.load(dir, LocalDate.parse("2026-11-21"), null);
        assertEquals(1, only21.totalKills());
        String md = all.markdown();
        assertTrue(md.contains("## 플레이어별"));
        assertTrue(md.contains("첫 킬: A → B"));
        assertTrue(md.contains("3연속 킬"));
        assertTrue(all.csv().startsWith(BOM + "이름,"));
        assertTrue(SeasonStats.load(dir.resolve("missing"), null, null).summary().get(1).contains("없습니다"));
    }
}
