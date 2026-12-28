package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.SizeGuide;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * A category's size chart, written by the admin as text: one row per line, the first line being the headings,
 * values separated by tabs (as pasted from a spreadsheet) or else by commas. Kept tab-separated.
 */
public final class SizeGuides {

    static final int MAX_SIZES = 30;
    static final int MAX_COLUMNS = 8;
    static final int MAX_CELL = 40;

    private SizeGuides() {
    }

    /** The table for the product page; null when the category has none. */
    public static SizeGuide parse(String stored) {
        List<List<String>> rows = rows(stored);
        if (rows.size() < 2) {
            return null;
        }
        List<String> columns = rows.getFirst();
        return new SizeGuide(columns, rows.subList(1, rows.size()).stream().map(r -> pad(r, columns.size())).toList());
    }

    /** Checks what the admin wrote and returns it tab-separated; null removes the guide. */
    public static String normalize(String text) {
        List<List<String>> rows = rows(text);
        if (rows.isEmpty()) {
            return null;
        }
        List<String> columns = rows.getFirst();
        if (rows.size() < 2) {
            throw invalid("Add a heading row and then one row per size.");
        }
        if (columns.size() < 2) {
            throw invalid("Each row needs at least two values, like a size and a measurement.");
        }
        if (columns.size() > MAX_COLUMNS) {
            throw invalid("Use at most " + MAX_COLUMNS + " columns.");
        }
        if (rows.size() - 1 > MAX_SIZES) {
            throw invalid("Use at most " + MAX_SIZES + " sizes.");
        }
        if (columns.stream().anyMatch(String::isEmpty)) {
            throw invalid("Give every column a heading.");
        }
        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).size() > columns.size()) {
                throw invalid("Row " + (i + 1) + " has more values than there are headings.");
            }
        }
        if (rows.stream().flatMap(List::stream).anyMatch(cell -> cell.length() > MAX_CELL)) {
            throw invalid("Keep each value to " + MAX_CELL + " characters.");
        }
        return String.join("\n", rows.stream().map(r -> String.join("\t", pad(r, columns.size()))).toList());
    }

    private static List<List<String>> rows(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String separator = text.contains("\t") ? "\t" : ",";
        List<List<String>> rows = new ArrayList<>();
        for (String line : text.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            List<String> cells = new ArrayList<>(Arrays.stream(line.split(separator, -1)).map(String::strip).toList());
            while (cells.size() > 1 && cells.getLast().isEmpty()) {
                cells.removeLast(); // a trailing separator
            }
            rows.add(cells);
        }
        return rows;
    }

    private static List<String> pad(List<String> row, int size) {
        List<String> out = new ArrayList<>(row);
        while (out.size() < size) {
            out.add("");
        }
        return List.copyOf(out);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("text", message));
    }
}
