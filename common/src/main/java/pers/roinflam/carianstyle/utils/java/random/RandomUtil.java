package pers.roinflam.carianstyle.utils.java.random;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public class RandomUtil {

    public static int getInt(int min, int max) {
        if (min >= max) {
            return min;
        }
        return min + ThreadLocalRandom.current().nextInt(max - min + 1);
    }

    public static boolean percentageChance(double probability) {
        if (probability <= 0) {
            return false;
        }
        if (probability >= 100) {
            return true;
        }
        return ThreadLocalRandom.current().nextDouble(100) < probability;
    }

    public static boolean percentageChance(double probability, int precision) {
        if (probability <= 0) {
            return false;
        }
        if (probability >= 100) {
            return true;
        }
        double multiplier = Math.pow(10, precision);
        int range = (int) (100 * multiplier);
        int threshold = (int) (probability * multiplier);
        return ThreadLocalRandom.current().nextInt(range) < threshold;
    }

    @Nonnull
    public static List<Integer> randomList(int totalNumber, int count) {
        List<Integer> list = new ArrayList<>(count);
        Random rand = ThreadLocalRandom.current();

        int leftNumber = totalNumber;
        int leftCount = count;

        for (int i = 0; i < count - 1; i++) {
            int number = 0;
            if (leftNumber > 0 && leftCount > 0) {
                int avg = leftNumber / leftCount;
                int maxAlloc = Math.max(1, avg * 2);
                number = rand.nextInt(maxAlloc) + 1;
                number = Math.min(number, leftNumber);
            }
            list.add(number);
            leftNumber -= number;
            leftCount--;
        }

        list.add(Math.max(0, leftNumber));
        return list;
    }
}