package com.echoton.basis.run;

import com.echoton.basis.config.Config;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Cleans up finished runs and their report files after {@code retentionDays}. Runs with undo entries are kept (ADR
 * 0002) until the run log is empty.
 */
@ApplicationScoped
public class Retention {

    private static final Logger LOG = Logger.getLogger(Retention.class);

    @Inject
    RunRepository repository;
    @Inject
    Config config;

    @ConfigProperty(name = "basis.data.path")
    String dataPath;

    private ScheduledExecutorService scheduler;

    void onStart(@Observes StartupEvent event) {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "retention");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(this::runSafely, 0, 6, TimeUnit.HOURS);
    }

    void onShutdown(@Observes ShutdownEvent event) {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    private void runSafely() {
        try {
            int count = cleanUp(Instant.now());
            if (count > 0) {
                LOG.infof("Retention: %d runs deleted", count);
            }
        } catch (RuntimeException e) {
            LOG.error("Retention failed", e);
        }
    }

    /** Returns the number of deleted runs. A leftover directory is harmless without a database row. */
    public int cleanUp(Instant now) {
        Instant cutoff = now.minus(Duration.ofDays(config.retentionDays()));
        int deleted = 0;
        for (String id : repository.expiredWithoutRunLog(cutoff)) {
            try {
                if (repository.delete(id)) {
                    deleteDirectory(Path.of(dataPath, "runs", id));
                    deleted++;
                }
            } catch (IOException | RuntimeException e) {
                LOG.warnf(e, "Run %s not deleted, will retry at the next cleanup", id);
            }
        }
        return deleted;
    }

    private static void deleteDirectory(Path root) throws IOException {
        if (!Files.exists(root, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> tree = Files.walk(root)) {
            for (Path p : (Iterable<Path>) tree.sorted(Comparator.reverseOrder())::iterator) {
                Files.delete(p);
            }
        }
    }
}
