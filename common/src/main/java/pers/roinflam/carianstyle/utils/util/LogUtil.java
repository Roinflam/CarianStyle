package pers.roinflam.carianstyle.utils.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.utils.Reference;

import javax.annotation.Nonnull;

public class LogUtil {

    private static final Logger LOGGER = LogManager.getLogger(Reference.MOD_ID);

    private static final String PREFIX = "[卡利亚式附魔] ";

    public static void info(@Nonnull String message) {
        LOGGER.info(PREFIX + message);
    }

    public static void info(@Nonnull String format, Object... args) {
        LOGGER.info(PREFIX + String.format(format, args));
    }

    public static void warn(@Nonnull String message) {
        LOGGER.warn(PREFIX + message);
    }

    public static void warn(@Nonnull String format, Object... args) {
        LOGGER.warn(PREFIX + String.format(format, args));
    }

    public static void error(@Nonnull String message) {
        LOGGER.error(PREFIX + message);
    }

    public static void error(@Nonnull String message, @Nonnull Throwable throwable) {
        LOGGER.error(PREFIX + message, throwable);
    }

    public static void error(@Nonnull String format, Object... args) {
        LOGGER.error(PREFIX + String.format(format, args));
    }

    public static void debug(@Nonnull String message) {
        if (ConfigLoader.enableDetailedLogging) {
            LOGGER.info(PREFIX + "[调试] " + message);
        }
    }

    public static void debug(@Nonnull String format, Object... args) {
        if (ConfigLoader.enableDetailedLogging) {
            LOGGER.info(PREFIX + "[调试] " + String.format(format, args));
        }
    }

    public static void debug(@Nonnull String message, @Nonnull Throwable throwable) {
        if (ConfigLoader.enableDetailedLogging) {
            LOGGER.info(PREFIX + "[调试] " + message, throwable);
        }
    }

    public static void separator() {
        LOGGER.info("========================================");
    }
}