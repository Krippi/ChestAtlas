package com.chestatlas.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory index of every remembered container for the current world context.
 * Cheap by construction: mutated only on container open/close and block-break events,
 * never on tick, so a plain map with a linear-scan search is fast enough even at
 * hundreds of entries.
 */
public final class ContainerIndex {
	private final Map<ContainerLocation, ContainerEntry> entries = new ConcurrentHashMap<>();

	public void put(ContainerEntry entry) {
		entries.put(entry.location(), entry);
	}

	public void remove(ContainerLocation location) {
		entries.remove(location);
	}

	public ContainerEntry get(ContainerLocation location) {
		return entries.get(location);
	}

	public Collection<ContainerEntry> all() {
		return entries.values();
	}

	public int size() {
		return entries.size();
	}

	public void clear() {
		entries.clear();
	}

	/** Strips {@code itemId} out of every entry (e.g. after blacklisting it), dropping any entry left empty. */
	public void removeItemsMatching(String itemId) {
		entries.values().removeIf(entry -> {
			entry.items.removeIf(item -> item.itemId.equals(itemId));
			return entry.isEmpty();
		});
	}

	/** Drops every remembered container of the given block type (e.g. after blacklisting that container type). */
	public void removeEntriesOfContainerType(String containerType) {
		entries.values().removeIf(entry -> entry.containerType.equals(containerType));
	}

	public void replaceAll(Collection<ContainerEntry> newEntries) {
		entries.clear();
		for (ContainerEntry entry : newEntries) {
			put(entry);
		}
	}

	public List<SearchResult> search(String query) {
		List<SearchResult> results = new ArrayList<>();
		for (ContainerEntry entry : entries.values()) {
			for (IndexedItem item : entry.items) {
				if (item.matchesSearch(query)) {
					results.add(new SearchResult(entry, item));
				}
			}
		}
		return results;
	}
}
