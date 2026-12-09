package com.example.comparator.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * Result for one compared path (or file pair, or inline document pair). Fields that do not apply are omitted:
 * {@code IDENTICAL} results have no {@code differences}, {@code ERROR} results have no counts.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({ "path", "status", "summary", "differenceCount", "byType", "differences", "sourceUrl", "targetUrl", "sourceDurationMs", "targetDurationMs", "sourceDuplicatesIgnored",
        "targetDuplicatesIgnored", "sourceFile",
        "targetFile", "reportFile" })
public record PathResult(
        String path,
        ResultStatus status,
        String summary,
        Integer differenceCount,
        Map<DifferenceType, Integer> byType,
        List<Difference> differences,
        String sourceUrl,
        String targetUrl,
        Long sourceDurationMs,
        Long targetDurationMs,
        Integer sourceDuplicatesIgnored,
        Integer targetDuplicatesIgnored,
        String sourceFile,
        String targetFile,
        String reportFile) {

    /** IDENTICAL when the list is empty, otherwise DIFFERENT with the full list, its count and counts by type. */
    public static PathResult compared(String path, List<Difference> differences, String sourceFile, String targetFile) {
        if (differences.isEmpty()) {
            return new PathResult(path, ResultStatus.IDENTICAL, "identical", null, null, null, null, null, null, null, null, null,
                    sourceFile, targetFile, null);
        }
        Map<DifferenceType, Integer> byType = new LinkedHashMap<>();
        for (Difference difference : differences) {
            byType.merge(difference.type(), 1, Integer::sum);
        }
        int count = differences.size();
        String summary = count + (count == 1 ? " difference" : " differences");
        return new PathResult(path, ResultStatus.DIFFERENT, summary, count, byType, List.copyOf(differences),
                null, null, null, null, null, null, sourceFile, targetFile, null);
    }

    public static PathResult error(String path, String message, String sourceFile, String targetFile) {
        return new PathResult(path, ResultStatus.ERROR, message, null, null, null, null, null, null, null, null, null, sourceFile, targetFile,
                null);
    }

    /** Same result, with the URLs that were called (live comparisons only; informational, never credentials). */
    public PathResult withUrls(String sourceUrl, String targetUrl) {
        return new PathResult(path, status, summary, differenceCount, byType, differences, sourceUrl, targetUrl,
                sourceDurationMs, targetDurationMs, sourceDuplicatesIgnored, targetDuplicatesIgnored, sourceFile,
                targetFile, reportFile);
    }

    /**
     * Same result, with the time each service took to deliver its JSON, in milliseconds (live comparisons only): from
     * sending the request to having the body read and parsed.
     */
    public PathResult withDurations(long sourceMillis, long targetMillis) {
        return new PathResult(path, status, summary, differenceCount, byType, differences, sourceUrl, targetUrl,
                sourceMillis, targetMillis, sourceDuplicatesIgnored, targetDuplicatesIgnored, sourceFile, targetFile,
                reportFile);
    }

    /**
     * Same result, with how many duplicate array elements were ignored in each document ({@code ignoreDuplicates}).
     * A count is only added for a side where something was ignored.
     */
    public PathResult withDuplicatesIgnored(int sourceCount, int targetCount) {
        if (sourceCount == 0 && targetCount == 0) {
            return this;
        }
        return new PathResult(path, status, summary, differenceCount, byType, differences, sourceUrl, targetUrl,
                sourceDurationMs, targetDurationMs, sourceCount > 0 ? sourceCount : null, targetCount > 0 ? targetCount : null,
                sourceFile, targetFile, reportFile);
    }

    /** Same result, with the location of its saved report (relative to {@code output.directory}). */
    public PathResult withReportFile(String reportFile) {
        return new PathResult(path, status, summary, differenceCount, byType, differences, sourceUrl, targetUrl,
                sourceDurationMs, targetDurationMs, sourceDuplicatesIgnored, targetDuplicatesIgnored, sourceFile,
                targetFile, reportFile);
    }
}
