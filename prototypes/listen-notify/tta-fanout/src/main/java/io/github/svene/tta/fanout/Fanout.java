package io.github.svene.tta.fanout;

import java.util.function.Consumer;

/**
 * Carries a message to every replica of the application, the sending one included. Messages are hints: one may be lost,
 * and then {@code onGap} is called, so whoever listens reads the current state again.
 * <p>
 * The default bean, {@link LocalFanout}, serves one replica. A bean of another artifact, such as
 * {@code tta-fanout-postgres}, replaces it by being on the runtime classpath.
 */
public interface Fanout {

    /**
     * Sends the message to every replica. Call it after the state it speaks of is committed. It may block, so not from
     * an event loop. It never throws: if the message cannot be sent, the failure is logged and the message goes to this
     * replica's listeners only.
     */
    void send(String message);

    /**
     * Registers this replica's listener, at startup.
     *
     * @param onMessage gets each message, also this replica's own; called once per message
     * @param onGap     called each time messages may have been missed: after every (re)connect, the first included
     */
    void listen(Consumer<String> onMessage, Runnable onGap);
}
