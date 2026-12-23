package io.github.svene.tta.fanout.postgres;

import io.github.svene.tta.fanout.Fanout;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import org.postgresql.Driver;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Sends with {@code pg_notify} on a pooled connection, and listens on one connection of its own, held by a virtual
 * thread. That connection must reach Postgres's primary directly: {@code LISTEN} works neither through PgBouncer's
 * transaction pooling nor on a hot standby.
 */
@ApplicationScoped
public class PostgresFanout implements Fanout {

    private static final Logger LOG = Logger.getLogger(PostgresFanout.class);

    private record Listener(Consumer<String> onMessage, Runnable onGap) {
    }

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    @Inject
    DataSource dataSource;

    /** Postgres scopes a channel to its database: applications that share one need different channels. */
    @ConfigProperty(name = "tta.fanout.postgres.channel", defaultValue = "tta_fanout")
    String channel;

    /** Where to listen; set it when the datasource goes through a pooler. */
    @ConfigProperty(name = "tta.fanout.postgres.listen-url")
    String listenUrl;

    @ConfigProperty(name = "quarkus.datasource.username")
    String username;

    @ConfigProperty(name = "quarkus.datasource.password")
    String password;

    /** How long the connection may be silent before it is probed, which finds a connection that died unnoticed. */
    @ConfigProperty(name = "tta.fanout.postgres.probe-after", defaultValue = "10s")
    Duration probeAfter;

    private Thread loop;

    void start(@Observes StartupEvent event) {
        loop = Thread.ofVirtual().name("fanout-listen").start(this::listenForever);
    }

    void stop(@Observes ShutdownEvent event) {
        loop.interrupt();
    }

    @Override
    public void listen(Consumer<String> onMessage, Runnable onGap) {
        listeners.add(new Listener(onMessage, onGap));
    }

    @Override
    public void send(String message) {
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement("select pg_notify(?, ?)")) {
            s.setQueryTimeout(2);
            s.setString(1, channel);
            s.setString(2, message);
            s.execute();
        } catch (SQLException e) {
            LOG.warnf("FANOUT_SEND_FAILED only this replica gets the message: %s", e.getMessage());
            deliver(message);
        }
    }

    private void listenForever() {
        long delay = 500;
        while (!Thread.currentThread().isInterrupted()) {
            try (Connection c = connect()) {
                try (Statement s = c.createStatement()) {
                    s.execute("LISTEN \"" + channel.replace("\"", "\"\"") + "\"");
                }
                LOG.infof("FANOUT_LISTENING channel=%s", channel);
                delay = 500;
                listeners.forEach(l -> safely(l.onGap()));
                receive(c);
            } catch (SQLException e) {
                if (Thread.currentThread().isInterrupted()) return;
                LOG.warnf("FANOUT_LISTEN_LOST retry in %d ms: %s", delay, e.getMessage());
                try {
                    Thread.sleep((long) (delay * (0.7 + Math.random() * 0.6)));
                } catch (InterruptedException stop) {
                    return;
                }
                delay = Math.min(delay * 2, 10_000);
            }
        }
    }

    private void receive(Connection c) throws SQLException {
        PGConnection pg = c.unwrap(PGConnection.class);
        while (!Thread.currentThread().isInterrupted()) {
            PGNotification[] notifications = pg.getNotifications((int) probeAfter.toMillis());
            if (notifications == null || notifications.length == 0) {
                if (!c.isValid(5)) throw new SQLException("no answer to the probe");
                continue;
            }
            for (PGNotification n : notifications) {
                deliver(n.getParameter());
            }
        }
    }

    private Connection connect() throws SQLException {
        Properties p = new Properties();
        p.setProperty("user", username);
        p.setProperty("password", password);
        p.setProperty("ApplicationName", "fanout-listen");
        p.setProperty("connectTimeout", "5");
        p.setProperty("loginTimeout", "10");
        Connection c = new Driver().connect(listenUrl, p);
        if (c == null) throw new SQLException("not a Postgres URL: " + listenUrl);
        return c;
    }

    private void deliver(String message) {
        listeners.forEach(l -> safely(() -> l.onMessage().accept(message)));
    }

    private static void safely(Runnable listener) {
        try {
            listener.run();
        } catch (RuntimeException e) {
            LOG.error("FANOUT_LISTENER_FAILED", e);
        }
    }
}
