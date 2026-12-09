package pers.roinflam.carianstyle.codex;

import net.minecraft.network.chat.Component;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

// 按原作题材分组，和 MC 百科上的资料页一致。EnchantmentCategory 是实现分类，
// 玩家看不出同一类里的附魔有什么共同点，挪到详情页当一行信息。
public enum CodexTheme {

    CARIAN_ROYALTY("carian_royalty", 0xFF8FB8E8),

    ERDTREE("erdtree", 0xFFE8D48A),

    BEAST("beast", 0xFFC49A6C),

    TWO_FINGERS("two_fingers", 0xFFB9AE97),

    TALISMAN("talisman", 0xFFB0B6C8),

    STANCE("stance", 0xFF9FD0C8),

    GOLDEN_ORDER("golden_order", 0xFFE0C060),

    GOD_DEVOURING_SERPENT("god_devouring_serpent", 0xFF8FC48F),

    TARNISHED("tarnished", 0xFFC9BFA8),

    CRUCIBLE("crucible", 0xFFD09A5A),

    FLAME("flame", 0xFFE8874A),

    RADAHN("radahn", 0xFFE07A5A),

    CURSE("curse", 0xFF9A7FB0),

    ANCIENT_DRAGON("ancient_dragon", 0xFFE0D060),

    SCARLET_ROT("scarlet_rot", 0xFFD06A4A),

    ASH_OF_WAR("ash_of_war", 0xFFC8C0B0),

    FRENZIED_FLAME("frenzied_flame", 0xFFE8B040),

    SLEEP("sleep", 0xFFB49AD8),

    MOHGWYN("mohgwyn", 0xFFC85A5A),

    LORETTA("loretta", 0xFFA8C0E0),

    ANCESTRAL("ancestral", 0xFF7FC0A0),

    MALENIA("malenia", 0xFFE09090),

    DEATH_RUNE("death_rune", 0xFF8A96A8),

    GLINTSTONE("glintstone", 0xFF9AB8E8),

    STARS("stars", 0xFFA8A8E0);

    private final String key;

    private final int accentColor;

    private final String langKey;

    CodexTheme(String key, int accentColor) {
        this.key = key;
        this.accentColor = accentColor;
        this.langKey = "carianstyle.codex.theme." + key;
    }

    @Nonnull
    public String getKey() {
        return key;
    }

    public int getAccentColor() {
        return accentColor;
    }

    @Nonnull
    public Component getDisplayName() {
        return Component.translatable(langKey);
    }

    // 忘了登记的新附魔会落到 resolve 的兜底分支，不报错也不会从列表里消失
    private static final Map<String, CodexTheme> BY_ID = new HashMap<>();

    static {
        BY_ID.put("carian_phalanx", CARIAN_ROYALTY);
        BY_ID.put("carian_retaliation", CARIAN_ROYALTY);
        BY_ID.put("greatblade_phalanx", CARIAN_ROYALTY);
        BY_ID.put("lucidity", CARIAN_ROYALTY);
        BY_ID.put("blessing_of_the_erdtree", ERDTREE);
        BY_ID.put("golden_vow", ERDTREE);
        BY_ID.put("protection_of_the_erdtree", ERDTREE);
        BY_ID.put("beast_robust", BEAST);
        BY_ID.put("beast_vitality", BEAST);
        BY_ID.put("exclude", TWO_FINGERS);
        BY_ID.put("blessed_dew_talisman", TALISMAN);
        BY_ID.put("blue_feathered_branchsword", TALISMAN);
        BY_ID.put("concealing_veil", TALISMAN);
        BY_ID.put("daedicar_woe", TALISMAN);
        BY_ID.put("dragoncrest_greatshield", TALISMAN);
        BY_ID.put("godskin_swaddling", TALISMAN);
        BY_ID.put("golden_dung_turtle", TALISMAN);
        BY_ID.put("green_turtle", TALISMAN);
        BY_ID.put("hard_arrow", TALISMAN);
        BY_ID.put("long_tail_cat", TALISMAN);
        BY_ID.put("magic_scorpion_charm", TALISMAN);
        BY_ID.put("red_feathered_branchsword", TALISMAN);
        BY_ID.put("realm_of_magic", STANCE);
        BY_ID.put("topps_stand", STANCE);
        BY_ID.put("causality_principle", GOLDEN_ORDER);
        BY_ID.put("golden_law", GOLDEN_ORDER);
        BY_ID.put("holy_ground", GOLDEN_ORDER);
        BY_ID.put("immutable_shield", GOLDEN_ORDER);
        BY_ID.put("indomitable", GOLDEN_ORDER);
        BY_ID.put("prayerful_strike", GOLDEN_ORDER);
        BY_ID.put("regressive_principle", GOLDEN_ORDER);
        BY_ID.put("sacred_blade", GOLDEN_ORDER);
        BY_ID.put("sacred_order", GOLDEN_ORDER);
        BY_ID.put("blasphemy", GOD_DEVOURING_SERPENT);
        BY_ID.put("warrior", TARNISHED);
        BY_ID.put("crucible_knot_talisman", CRUCIBLE);
        BY_ID.put("crucible_scale_talisman", CRUCIBLE);
        BY_ID.put("furnace_feather", CRUCIBLE);
        BY_ID.put("fire_devoured", FLAME);
        BY_ID.put("fire_gives_power", FLAME);
        BY_ID.put("giant_flame", FLAME);
        BY_ID.put("healing_by_fire", FLAME);
        BY_ID.put("shelter_of_fire", FLAME);
        BY_ID.put("broken_star", RADAHN);
        BY_ID.put("call_star", RADAHN);
        BY_ID.put("bad_omen", CURSE);
        BY_ID.put("eat_shit", CURSE);
        BY_ID.put("ancient_dragon_lightning", ANCIENT_DRAGON);
        BY_ID.put("precise_lightning", ANCIENT_DRAGON);
        BY_ID.put("time_reversal", ANCIENT_DRAGON);
        BY_ID.put("vic_dragon_thunder", ANCIENT_DRAGON);
        BY_ID.put("dragon_breath_corruption", SCARLET_ROT);
        BY_ID.put("scarlet_lonia", SCARLET_ROT);
        BY_ID.put("scarlet_rot", SCARLET_ROT);
        BY_ID.put("assassin_gambit", ASH_OF_WAR);
        BY_ID.put("continuous_shooting", ASH_OF_WAR);
        BY_ID.put("corpse_piler", ASH_OF_WAR);
        BY_ID.put("cragblade", ASH_OF_WAR);
        BY_ID.put("double_slash", ASH_OF_WAR);
        BY_ID.put("freezing_earthquake", ASH_OF_WAR);
        BY_ID.put("gravitas", ASH_OF_WAR);
        BY_ID.put("incision", ASH_OF_WAR);
        BY_ID.put("lion_claw", ASH_OF_WAR);
        BY_ID.put("lunge_up", ASH_OF_WAR);
        BY_ID.put("offer_sword", ASH_OF_WAR);
        BY_ID.put("parry", ASH_OF_WAR);
        BY_ID.put("patience", ASH_OF_WAR);
        BY_ID.put("quickstep", ASH_OF_WAR);
        BY_ID.put("repeating_thrust", ASH_OF_WAR);
        BY_ID.put("shield_bash", ASH_OF_WAR);
        BY_ID.put("sky_shot", ASH_OF_WAR);
        BY_ID.put("stamp_sweep", ASH_OF_WAR);
        BY_ID.put("sword_dance", ASH_OF_WAR);
        BY_ID.put("unsheathe", ASH_OF_WAR);
        BY_ID.put("vowed_revenge", ASH_OF_WAR);
        BY_ID.put("calamity", FRENZIED_FLAME);
        BY_ID.put("empty_epilepsy_fire", FRENZIED_FLAME);
        BY_ID.put("epilepsy_fire", FRENZIED_FLAME);
        BY_ID.put("epilepsy_spread", FRENZIED_FLAME);
        BY_ID.put("howl_shabriri", FRENZIED_FLAME);
        BY_ID.put("hypnotic_arrow", SLEEP);
        BY_ID.put("hypnotic_smoke", SLEEP);
        BY_ID.put("blood", MOHGWYN);
        BY_ID.put("blood_blade", MOHGWYN);
        BY_ID.put("blood_collection", MOHGWYN);
        BY_ID.put("blood_slash", MOHGWYN);
        BY_ID.put("loretta_big_bow", LORETTA);
        BY_ID.put("loretta_trick", LORETTA);
        BY_ID.put("ancestral_spirit_horn", ANCESTRAL);
        BY_ID.put("ancestral_spirits", ANCESTRAL);
        BY_ID.put("aeonia", MALENIA);
        BY_ID.put("corrupted_wing_sword", MALENIA);
        BY_ID.put("mikaela_blade", MALENIA);
        BY_ID.put("millicent_prosthesis", MALENIA);
        BY_ID.put("waterfowl_flurry", MALENIA);
        BY_ID.put("black_flame_blade", DEATH_RUNE);
        BY_ID.put("black_flame_ritual", DEATH_RUNE);
        BY_ID.put("black_flame_shelter", DEATH_RUNE);
        BY_ID.put("death_blade", DEATH_RUNE);
        BY_ID.put("doomed_death", DEATH_RUNE);
        BY_ID.put("invisible_weapon", DEATH_RUNE);
        BY_ID.put("living_corpse", DEATH_RUNE);
        BY_ID.put("pyroxene_ice", GLINTSTONE);
        BY_ID.put("rock_blaster", GLINTSTONE);
        BY_ID.put("scholar_shield", GLINTSTONE);
        BY_ID.put("starlight", GLINTSTONE);
        BY_ID.put("wave_stone_magic", GLINTSTONE);
        BY_ID.put("adura_moonlight_sword", STARS);
        BY_ID.put("dark_abandoned_child", STARS);
        BY_ID.put("dark_moon", STARS);
        BY_ID.put("full_moon", STARS);
        BY_ID.put("moon_of_noxtura", STARS);
        BY_ID.put("stars_law", STARS);
    }

    @Nullable
    public static CodexTheme resolve(@Nullable String id) {
        return id == null ? null : BY_ID.get(id);
    }
}
