package io.github.svene.tta.fanout;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** One replica: a message goes straight to this replica's listeners, in the caller's thread. It has no gaps. */
@DefaultBean
@ApplicationScoped
public class LocalFanout implements Fanout {

    private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();

    @Override
    public void send(String message) {
        listeners.forEach(listener -> listener.accept(message));
    }

    @Override
    public void listen(Consumer<String> onMessage, Runnable onGap) {
        listeners.add(onMessage);
    }
}
