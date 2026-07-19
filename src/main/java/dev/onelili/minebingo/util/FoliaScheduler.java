package dev.onelili.minebingo.util;

import com.tcoded.folialib.FoliaLib;
import com.tcoded.folialib.enums.EntityTaskResult;
import com.tcoded.folialib.impl.PlatformScheduler;
import com.tcoded.folialib.wrapper.task.WrappedTask;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Small project-local facade around FoliaLib.
 *
 * <p>Global tasks are only for plugin state and server-global operations. Entity
 * and world access must use the entity and location methods respectively.</p>
 */
public final class FoliaScheduler {

    private final FoliaLib foliaLib;
    private final PlatformScheduler scheduler;

    public FoliaScheduler(Plugin plugin) {
        this.foliaLib = new FoliaLib(plugin);
        this.scheduler = foliaLib.getScheduler();
    }

    public CompletableFuture<Void> runGlobal(Runnable task) {
        if (scheduler.isGlobalTickThread()) {
            return runImmediately(task);
        }
        return scheduler.runNextTick(ignored -> task.run());
    }

    public WrappedTask runGlobalLater(Runnable task, long delayTicks) {
        return scheduler.runLater(task, Math.max(1L, delayTicks));
    }

    public WrappedTask runGlobalTimer(Runnable task, long delayTicks, long periodTicks) {
        return scheduler.runTimer(task, Math.max(1L, delayTicks), Math.max(1L, periodTicks));
    }

    public CompletableFuture<EntityTaskResult> runAtEntity(Entity entity, Runnable task) {
        boolean owned = false;
        try {
            owned = scheduler.isOwnedByCurrentRegion(entity);
        } catch (RuntimeException ignored) {
            // The entity may have retired between lookup and the ownership check.
        }
        if (owned) {
            try {
                task.run();
                return CompletableFuture.completedFuture(EntityTaskResult.SUCCESS);
            } catch (Throwable throwable) {
                return CompletableFuture.failedFuture(throwable);
            }
        }
        return scheduler.runAtEntity(entity, ignored -> task.run());
    }

    public CompletableFuture<EntityTaskResult> runAtEntity(
            Entity entity, Runnable task, Runnable retiredFallback) {
        boolean owned = false;
        try {
            owned = scheduler.isOwnedByCurrentRegion(entity);
        } catch (RuntimeException ignored) {
            // Let FoliaLib invoke the supplied fallback if the entity is retired.
        }
        if (owned) {
            try {
                task.run();
                return CompletableFuture.completedFuture(EntityTaskResult.SUCCESS);
            } catch (Throwable throwable) {
                return CompletableFuture.failedFuture(throwable);
            }
        }
        return scheduler.runAtEntityWithFallback(entity, ignored -> task.run(), retiredFallback);
    }

    public WrappedTask runAtEntityLater(Entity entity, Runnable task, long delayTicks) {
        return scheduler.runAtEntityLater(entity, task, Math.max(1L, delayTicks));
    }

    public CompletableFuture<Void> runAtLocation(Location location, Runnable task) {
        boolean owned = false;
        try {
            owned = scheduler.isOwnedByCurrentRegion(location);
        } catch (RuntimeException ignored) {
            // Queueing through FoliaLib will provide the correct region context.
        }
        if (owned) return runImmediately(task);
        return scheduler.runAtLocation(location, ignored -> task.run());
    }

    public CompletableFuture<Boolean> teleportAsync(Entity entity, Location destination) {
        return scheduler.teleportAsync(entity, destination);
    }

    public Player getPlayer(UUID uuid) {
        return scheduler.getPlayer(uuid);
    }

    public boolean isFolia() {
        return foliaLib.isFolia();
    }

    public void cancelAllTasks() {
        scheduler.cancelAllTasks();
    }

    private static CompletableFuture<Void> runImmediately(Runnable task) {
        try {
            task.run();
            return CompletableFuture.completedFuture(null);
        } catch (Throwable throwable) {
            return CompletableFuture.failedFuture(throwable);
        }
    }
}
