package utils;

import model.User;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Generic pagination container and type-safe collection utility class.
 * Demonstrates Generic Classes, Generic Methods, Diamond Operator,
 * Bounded Type Parameters (&lt;T extends User&gt;), and Wildcards (? extends User, ? super T).
 */
public class Page<T> {

    private final List<T> items;
    private final int pageNumber;
    private final int pageSize;
    private final long totalItems;
    private final int totalPages;

    public Page(List<T> items, int pageNumber, int pageSize, long totalItems) {
        this.items = items != null ? Collections.unmodifiableList(new ArrayList<>(items)) : Collections.emptyList();
        this.pageNumber = pageNumber;
        this.pageSize = pageSize;
        this.totalItems = totalItems;
        this.totalPages = (pageSize > 0) ? (int) Math.ceil((double) totalItems / pageSize) : 1;
    }

    public List<T> getItems() {
        return items;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public int getPageSize() {
        return pageSize;
    }

    public long getTotalItems() {
        return totalItems;
    }

    public int getTotalPages() {
        return Math.max(1, totalPages);
    }

    public boolean hasNext() {
        return pageNumber < getTotalPages();
    }

    public boolean hasPrevious() {
        return pageNumber > 1;
    }

    /**
     * Generic pagination helper using Java Streams skip() and limit().
     */
    public static <T> Page<T> of(List<T> source, int pageNumber, int pageSize) {
        if (source == null || source.isEmpty()) {
            return new Page<>(Collections.emptyList(), 1, pageSize, 0);
        }
        int safeSize = Math.max(1, pageSize);
        int totalPages = Math.max(1, (int) Math.ceil((double) source.size() / safeSize));
        int safePage = Math.max(1, Math.min(pageNumber, totalPages));
        long offset = (long) (safePage - 1) * safeSize;

        List<T> slice = source.stream()
                .skip(offset)
                .limit(safeSize)
                .collect(Collectors.toList());

        return new Page<>(slice, safePage, safeSize, source.size());
    }

    /**
     * Generic method with lower-bounded comparator wildcard (? super T)
     * demonstrating Stream filtering and sorting.
     */
    public static <T> List<T> filterAndSort(List<T> source, Predicate<T> predicate, Comparator<? super T> comparator) {
        if (source == null) {
            return Collections.emptyList();
        }
        return source.stream()
                .filter(predicate)
                .sorted(comparator)
                .collect(Collectors.toList());
    }

    /**
     * Generic method with bounded type parameter (&lt;T extends User&gt;)
     * to filter any User subclass (Student, Company, Admin) safely.
     */
    public static <T extends User> List<T> filterUsersByDomain(List<T> users, Predicate<T> rule) {
        if (users == null) {
            return Collections.emptyList();
        }
        return users.stream()
                .filter(rule)
                .collect(Collectors.toList());
    }

    /**
     * Wildcard method (? extends User) printing a unified summary of any User subtype list.
     */
    public static void printUserSummaryList(List<? extends User> users, String title) {
        System.out.println("----------------------------------------------------------------");
        System.out.printf("  %s (Count: %d)%n", title, users != null ? users.size() : 0);
        System.out.println("----------------------------------------------------------------");
        if (users == null || users.isEmpty()) {
            System.out.println("  No matching records.");
            return;
        }
        users.forEach(u -> System.out.println("  • " + u.toString()));
    }
}
