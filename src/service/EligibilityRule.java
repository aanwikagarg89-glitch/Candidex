package service;

import model.Student;

/**
 * Custom functional interface representing a dynamic placement eligibility rule.
 * Used with Lambda expressions and Stream pipelines for flexible filtering.
 */
@FunctionalInterface
public interface EligibilityRule {

    boolean test(Student student);

    /**
     * Composes two eligibility rules with logical AND.
     */
    default EligibilityRule and(EligibilityRule other) {
        return student -> this.test(student) && other.test(student);
    }
}
