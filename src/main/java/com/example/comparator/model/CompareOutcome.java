package com.example.comparator.model;

import java.util.List;

/**
 * Result of comparing two documents: the differences, and how many duplicate array elements were ignored in each
 * document ({@code ignoreDuplicates}; always 0 when the option is off).
 */
public record CompareOutcome(List<Difference> differences, int sourceDuplicatesIgnored, int targetDuplicatesIgnored) {
}
