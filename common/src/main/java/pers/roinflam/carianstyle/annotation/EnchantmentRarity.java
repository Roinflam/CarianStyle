package pers.roinflam.carianstyle.annotation;

public enum EnchantmentRarity {
    UNCOMMON(5, 5, 10),

    RARE(3, 10, 15),

    VERY_RARE(1, 38, 0);

    private final int maxLevel;
    private final int baseEnchantability;
    private final int levelMultiplier;

    EnchantmentRarity(int maxLevel, int baseEnchantability, int levelMultiplier) {
        this.maxLevel = maxLevel;
        this.baseEnchantability = baseEnchantability;
        this.levelMultiplier = levelMultiplier;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public int getBaseEnchantability() {
        return baseEnchantability;
    }

    public int getLevelMultiplier() {
        return levelMultiplier;
    }

    public int calculateEnchantability(int level, double difficultyMultiplier) {
        if (this == VERY_RARE) {
            return (int) (baseEnchantability * difficultyMultiplier);
        }
        return (int) ((baseEnchantability + (level - 1) * levelMultiplier) * difficultyMultiplier);
    }
}