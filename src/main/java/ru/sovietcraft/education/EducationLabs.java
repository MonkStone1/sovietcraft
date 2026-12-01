package ru.sovietcraft.education;

import ru.sovietcraft.world.NpcRegistry;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.*;

/** Практика: лабораторные работы, диплом и прогулы — сдача предметов в мир. */
final class EducationLabs {
    private EducationLabs() { }

    static void recordTruancy(ServerPlayer p) {
        long day = new GameClock().day(p.getServer()).value();
        if (SovietWorld.active().profile(p.getUUID()).education().recordTruancy(day)) {
            SovietWorld.active().profile(p.getUUID()).changeRating(-1);
            Chat.say(p, "Три прогула за сутки — замечание: партийный рейтинг −1.", ChatFormatting.GOLD);
        }
    }

    static void returnPlanks(ServerPlayer p, Lesson le) {
        if (!"sch102-2".equals(le.id())) return;
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(Items.OAK_PLANKS, Education.PRACTICE_PLANKS);
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    static boolean profileLessonsDone(Career c, Faculty f) {
        for (Lesson l : QuestionBank.profileLessons(f)) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    static String labDescription(Faculty f) {
        return switch (f) {
            case MINING -> "8 угля + 4 железной руды";
            case AGRO -> "16 пшеницы + 8 картофеля";
            default -> "32 булыжника + 16 стекла";
        };
    }

    static String diplomaDescription(Faculty f) {
        return switch (f) {
            case MINING -> "3 железные кирки";
            case AGRO -> "3 буханки хлеба";
            default -> "3 стекла";
        };
    }

    static void takeLabItems(ServerPlayer p, Faculty f) {
        switch (f) {
            case MINING -> { Wallet.take(p, Items.COAL, Education.LAB_COAL); Wallet.take(p, Items.IRON_ORE, Education.LAB_IRON_ORE); }
            case AGRO -> { Wallet.take(p, Items.WHEAT, Education.LAB_WHEAT); Wallet.take(p, Items.POTATO, Education.LAB_POTATO); }
            default -> { Wallet.take(p, Items.COBBLESTONE, Education.LAB_COBBLE); Wallet.take(p, Items.GLASS, Education.LAB_GLASS); }
        }
    }

    static boolean hasLabItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Wallet.count(p, Items.COAL) >= Education.LAB_COAL && Wallet.count(p, Items.IRON_ORE) >= Education.LAB_IRON_ORE;
            case AGRO -> Wallet.count(p, Items.WHEAT) >= Education.LAB_WHEAT && Wallet.count(p, Items.POTATO) >= Education.LAB_POTATO;
            default -> Wallet.count(p, Items.COBBLESTONE) >= Education.LAB_COBBLE && Wallet.count(p, Items.GLASS) >= Education.LAB_GLASS;
        };
    }

    static void takeDiplomaItems(ServerPlayer p, Faculty f) {
        switch (f) {
            case MINING -> Wallet.take(p, Items.IRON_PICKAXE, Education.DIPLOMA_PICKAXES);
            case AGRO -> Wallet.take(p, Items.BREAD, Education.DIPLOMA_BREAD);
            default -> Wallet.take(p, Items.GLASS, Education.DIPLOMA_GLASS);
        }
    }

    static boolean hasDiplomaItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Wallet.count(p, Items.IRON_PICKAXE) >= Education.DIPLOMA_PICKAXES;
            case AGRO -> Wallet.count(p, Items.BREAD) >= Education.DIPLOMA_BREAD;
            default -> Wallet.count(p, Items.GLASS) >= Education.DIPLOMA_GLASS;
        };
    }

    static void submitLab(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (!NpcRegistry.nearAnyDean(p)) {
            Chat.say(p, "Лабораторную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty() == null || !c.faculty().equals(f.name())) {
            Chat.say(p, "Лабораторную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (c.hasLab(f.name())) {
            Chat.say(p, "Лабораторная уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!profileLessonsDone(c, f)) {
            Chat.say(p, "Лабораторная открывается после восьми профильных уроков.", ChatFormatting.RED);
            return;
        }
        if (!hasLabItems(p, f)) {
            Chat.say(p, "Нужно принести: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeLabItems(p, f);
        c.submitLab(f.name());
        Chat.say(p, "Лабораторная принята. Осталось дипломная работа: " + diplomaDescription(f) + ".", ChatFormatting.GREEN);
    }

    static void submitDiploma(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (!NpcRegistry.nearAnyDean(p)) {
            Chat.say(p, "Дипломную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty() == null || !c.faculty().equals(f.name())) {
            Chat.say(p, "Дипломную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (!EducationLessons.facultyPassed(c, f)) {
            Chat.say(p, "Сначала все 12 уроков (4 общих + 8 профильных).", ChatFormatting.RED);
            return;
        }
        if (!c.hasLab(f.name())) {
            Chat.say(p, "Сначала лабораторная: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        if (c.hasDiplomaWork(f.name())) {
            Chat.say(p, "Дипломная работа уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!hasDiplomaItems(p, f)) {
            Chat.say(p, "Нужно принести: " + diplomaDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeDiplomaItems(p, f);
        c.submitDiplomaWork(f.name());
        Chat.say(p, "Дипломная работа принята. Осталась защита — у декана.", ChatFormatting.GREEN);
    }
}
