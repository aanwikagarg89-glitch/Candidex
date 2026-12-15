package service;

import model.Student;
import utils.Page;
import utils.StudentCGPAComparator;
import utils.StudentPlacementScoreComparator;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.ArrayList;

/**
 * Intelligent ranking and filtering service utilizing Comparators,
 * Lambda expressions, Built-in Functional Interfaces (Predicate, Function, Consumer),
 * Custom Functional Interface (EligibilityRule), Method References, Streams, and PriorityQueue.
 */
public class RankingService {

    private final StudentCGPAComparator cgpaComparator = new StudentCGPAComparator();
    private final StudentPlacementScoreComparator scoreComparator = new StudentPlacementScoreComparator();

    /**
     * Ranks students strictly by CGPA (descending) using Java Streams and existing Comparator.
     */
    public List<Student> rankByCgpa(List<Student> students) {
        if (students == null) return Collections.emptyList();
        return students.stream()
                .sorted(cgpaComparator)
                .collect(Collectors.toList());
    }

    /**
     * Ranks students by holistic placement score using Stream sorting and Comparator.
     */
    public List<Student> rankByPlacementScore(List<Student> students) {
        if (students == null) return Collections.emptyList();
        return students.stream()
                .sorted(scoreComparator)
                .collect(Collectors.toList());
    }

    /**
     * Ranks students by number of technical skills (descending) using a Lambda Comparator,
     * with CGPA as tie-breaker.
     */
    public List<Student> rankBySkillCount(List<Student> students) {
        if (students == null) return Collections.emptyList();
        Comparator<Student> bySkillsDesc = (s1, s2) -> {
            int diff = Integer.compare(s2.getSkills().size(), s1.getSkills().size());
            return diff != 0 ? diff : cgpaComparator.compare(s1, s2);
        };
        return students.stream()
                .sorted(bySkillsDesc)
                .collect(Collectors.toList());
    }

    /**
     * Filters students using the custom @FunctionalInterface EligibilityRule.
     */
    public List<Student> filterEligible(List<Student> students, EligibilityRule rule) {
        if (students == null || rule == null) return Collections.emptyList();
        return students.stream()
                .filter(rule::test)
                .sorted(scoreComparator)
                .collect(Collectors.toList());
    }

    /**
     * Generic-friendly filtering with Java's built-in Predicate and custom Comparator.
     */
    public List<Student> filterAndRank(List<Student> students, Predicate<Student> predicate, Comparator<Student> comparator) {
        return Page.filterAndSort(students, predicate, comparator);
    }

    /**
     * Transforms ranked students into formatted display lines using Function&lt;Student, String&gt;.
     */
    public List<String> mapStudentLabels(List<Student> students, Function<Student, String> mapper) {
        if (students == null || mapper == null) return Collections.emptyList();
        return students.stream()
                .map(mapper)
                .collect(Collectors.toList());
    }

    /**
     * Applies a Consumer action (e.g. method reference System.out::println) to top-K students.
     */
    public void forEachTopK(List<Student> students, int k, Consumer<Student> action) {
        getTopKCandidates(students, k).forEach(action);
    }

    /**
     * Extracts top-K candidates using a PriorityQueue configured with scoreComparator.
     */
    public List<Student> getTopKCandidates(List<Student> students, int k) {
        if (students == null || students.isEmpty() || k <= 0) {
            return Collections.emptyList();
        }
        PriorityQueue<Student> pq = new PriorityQueue<>(scoreComparator);
        pq.addAll(students);

        List<Student> topK = new ArrayList<>();
        int count = 0;
        while (!pq.isEmpty() && count < k) {
            topK.add(pq.poll());
            count++;
        }
        return topK;
    }

    /**
     * Method-reference friendly helper returning a student's placement score.
     */
    public static double computeScore(Student s) {
        return StudentPlacementScoreComparator.calculateScore(s);
    }
}
