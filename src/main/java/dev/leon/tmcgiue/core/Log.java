package dev.leon.tmcgiue.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The bridge's log (the same logger as the platform's TmcgiUeBridgeClient.LOGGER). */
public final class Log {
    public static final Logger LOGGER = LoggerFactory.getLogger("TMCGI-UE-Bridge");

    private Log() {
    }
}
