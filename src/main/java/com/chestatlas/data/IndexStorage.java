package com.chestatlas.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Loads/saves a {@link ContainerIndex} to {@code config/chestatlas/<worldContext>.json}.
 * Writes are debounced and run off-thread so indexing a container never causes a hitch;
 * {@link #flushNow(ContainerIndex)} forces an immediate synchronous write for shutdown paths.
 */
public final class IndexStorage {
	private static final long DEBOUNCE_MILLIS = 3000L;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path directory;
	private final ScheduledExecutorService executor =
		Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "chestatlas-io");
			t.setDaemon(true);
			return t;
		});

	private String worldContext;
	private ScheduledFuture<?> pendingWrite;

	public IndexStorage(Path configDir) {
		this.directory = configDir.resolve("chestatlas");
	}

	public static String sanitizeContextKey(String raw) {
		return raw.replaceAll("[^a-zA-Z0-9._-]", "_");
	}

	private Path fileFor(String worldContext) {
		return directory.resolve(sanitizeContextKey(worldContext) + ".json");
	}

	/** Loads the index for a world context, switching the storage's active context to it. */
	public ContainerIndex load(String worldContext) {
		this.worldContext = worldContext;
		ContainerIndex index = new ContainerIndex();
		Path file = fileFor(worldContext);
		if (!Files.isRegularFile(file)) {
			return index;
		}
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			IndexFile data = GSON.fromJson(reader, IndexFile.class);
			if (data != null && data.entries != null) {
				index.replaceAll(data.entries);
			}
		} catch (IOException | RuntimeException e) {
			// Corrupt or unreadable file: start fresh rather than crashing the client.
		}
		return index;
	}

	/** Schedules a debounced async write; repeated calls within the debounce window coalesce. */
	public synchronized void scheduleSave(ContainerIndex index) {
		if (worldContext == null) {
			return;
		}
		if (pendingWrite != null) {
			pendingWrite.cancel(false);
		}
		pendingWrite = executor.schedule(() -> writeToDisk(worldContext, snapshot(index)),
			DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS);
	}

	/** Cancels any pending debounced write and writes synchronously on the calling thread. */
	public synchronized void flushNow(ContainerIndex index) {
		if (worldContext == null) {
			return;
		}
		if (pendingWrite != null) {
			pendingWrite.cancel(false);
			pendingWrite = null;
		}
		writeToDisk(worldContext, snapshot(index));
	}

	public void shutdown() {
		executor.shutdown();
	}

	private static List<ContainerEntry> snapshot(ContainerIndex index) {
		return new ArrayList<>(index.all());
	}

	private void writeToDisk(String worldContext, List<ContainerEntry> entries) {
		try {
			Files.createDirectories(directory);
			Path target = fileFor(worldContext);
			Path tmp = directory.resolve(target.getFileName().toString() + ".tmp");

			IndexFile data = new IndexFile();
			data.worldContext = worldContext;
			data.entries = entries;

			try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				GSON.toJson(data, writer);
			}
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			// Best-effort persistence; a failed write just means this snapshot is lost, not a crash.
		}
	}

	private static final class IndexFile {
		String worldContext;
		List<ContainerEntry> entries;
	}
}
