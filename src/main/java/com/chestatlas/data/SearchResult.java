package com.chestatlas.data;

/** A single matching item found at a single remembered location. */
public record SearchResult(ContainerEntry entry, IndexedItem item) {
}
